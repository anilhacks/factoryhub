package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.AnonymisedStore;
import com.efactory.hub.documents.FileContents;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.documents.internal.FileProperties.PurposeRule;
import com.efactory.hub.documents.internal.ObjectStorage.PresignedRequest;
import com.efactory.hub.documents.internal.ObjectStorage.UploadedPart;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.media.Schema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Uploads straight from the browser to storage in parts (ST-03.1, NFR-06) and short-lived download links
 * (ST-03.2, NFR-03). The browser asks for a URL per part, sends the part with its SHA-256, and can ask
 * which parts arrived to resume after a dropped connection. On completion the server checks every part's
 * size and the file's first bytes before the file can be used. Every download link issued is logged.
 */
@Service
class FileService implements Files, FileContents, AnonymisedStore {

    private static final Logger log = LoggerFactory.getLogger(FileService.class);
    private static final long MIN_PART_SIZE = 5L * 1024 * 1024;
    private static final int MAX_PARTS = 10_000;

    private final StoredFileRepository files;
    private final ObjectStorage storage;
    private final StorageProperties storageProperties;
    private final FileProperties properties;
    private final JdbcTemplate jdbc;

    FileService(StoredFileRepository files, ObjectStorage storage, StorageProperties storageProperties,
            FileProperties properties, JdbcTemplate jdbc) {
        this.files = files;
        this.storage = storage;
        this.storageProperties = storageProperties;
        this.properties = properties;
        this.jdbc = jdbc;
    }

    @Transactional
    public UploadSession start(FilePurpose purpose, String rawFileName, String contentType, long size) {
        PurposeRule rule = rule(purpose);
        if (rule.uploadPermission() == null) {
            throw new BusinessException("FILE_PURPOSE_SERVER_ONLY", HttpStatus.FORBIDDEN,
                    "Files of this kind are made by factoryHub, not uploaded");
        }
        Caller.requirePermission(rule.uploadPermission());
        UUID tenantId = rule.audience() == null ? null : Caller.requireTenant(rule.audience());
        if (!rule.types().contains(contentType)) {
            throw new BusinessException("FILE_TYPE_NOT_ALLOWED", HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "This type of file is not accepted here. Upload " + describeTypes(rule.types()));
        }
        if (size <= 0) {
            throw new BusinessException("FILE_EMPTY", HttpStatus.BAD_REQUEST, "The file is empty");
        }
        if (size > rule.maxSize().toBytes()) {
            throw new BusinessException("FILE_TOO_LARGE", HttpStatus.CONTENT_TOO_LARGE,
                    "The file is larger than " + rule.maxSize().toMegabytes() + " MB");
        }
        long partSize = Math.max(MIN_PART_SIZE, properties.partSize().toBytes());
        while ((size + partSize - 1) / partSize > MAX_PARTS) {
            partSize *= 2;
        }
        Instant now = Instant.now();
        StoredFile file = new StoredFile(purpose, tenantId, storageProperties.bucket(rule.bucket()),
                cleanName(rawFileName), contentType, size, partSize, Caller.requireUserId(),
                now.plus(properties.uploadTtl()));
        file.started(storage.startMultipartUpload(file.getBucket(), file.getObjectKey(), contentType));
        files.save(file);
        return session(file, List.of());
    }

    /** Which parts already arrived, so the browser can resume. */
    @Transactional(readOnly = true)
    public UploadSession status(UUID fileId) {
        StoredFile file = ownUpload(fileId);
        if (file.getStatus() != FileStatus.UPLOADING) {
            return session(file, List.of());
        }
        return session(file, goodParts(file).values().stream().map(UploadedPart::partNumber).sorted().toList());
    }

    @Transactional(readOnly = true)
    public PartUpload presignPart(UUID fileId, int partNumber, String sha256Base64) {
        StoredFile file = uploading(fileId);
        if (partNumber < 1 || partNumber > file.getPartCount()) {
            throw new BusinessException("PART_INVALID", HttpStatus.BAD_REQUEST, "No such part");
        }
        if (!isSha256(sha256Base64)) {
            throw new BusinessException("CHECKSUM_INVALID", HttpStatus.BAD_REQUEST,
                    "Send the part's SHA-256 checksum, Base64 encoded");
        }
        Instant expiresAt = Instant.now().plus(properties.partUrlTtl());
        PresignedRequest request = storage.presignPart(file.getBucket(), file.getObjectKey(), file.getUploadId(),
                partNumber, file.expectedPartSize(partNumber), sha256Base64, properties.partUrlTtl());
        return new PartUpload(partNumber, request.url().toString(), request.headers(), expiresAt);
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public FileInfo complete(UUID fileId) {
        StoredFile file = ownUpload(fileId);
        if (file.getStatus() == FileStatus.AVAILABLE) {
            return file.info();
        }
        requireUploading(file);
        Map<Integer, UploadedPart> parts = goodParts(file);
        if (parts.size() != file.getPartCount()) {
            throw new BusinessException("UPLOAD_INCOMPLETE", HttpStatus.CONFLICT,
                    "Some parts have not arrived yet (" + parts.size() + " of " + file.getPartCount() + ")");
        }
        List<UploadedPart> ordered = parts.values().stream()
                .sorted(Comparator.comparingInt(UploadedPart::partNumber)).toList();
        storage.completeMultipartUpload(file.getBucket(), file.getObjectKey(), file.getUploadId(), ordered);
        byte[] start = storage.readStart(file.getBucket(), file.getObjectKey(),
                (int) Math.min(FileTypes.BYTES_NEEDED, file.getSizeBytes()));
        if (!FileTypes.matches(file.getContentType(), start)) {
            storage.delete(file.getBucket(), file.getObjectKey());
            file.rejected("Content does not match " + file.getContentType());
            throw new BusinessException("FILE_CONTENT_MISMATCH", HttpStatus.UNPROCESSABLE_CONTENT,
                    "The file's content does not match its type. Upload the original PDF, JPG or PNG");
        }
        file.completed(Instant.now());
        return file.info();
    }

    @Transactional
    public void abort(UUID fileId) {
        StoredFile file = ownUpload(fileId);
        if (file.getStatus() == FileStatus.UPLOADING) {
            storage.abortMultipartUpload(file.getBucket(), file.getObjectKey(), file.getUploadId());
            file.aborted();
        }
    }

    /**
     * A link valid for a few minutes. The company the file belongs to may download it, and staff with a
     * read permission for its purpose. Anyone else is told the file does not exist.
     */
    @Transactional
    public DownloadLink downloadLink(UUID fileId) {
        return downloadLink(fileId, false);
    }

    /** As {@link #downloadLink(UUID)}; {@code inline} lets the browser show a PDF or image instead of saving it. */
    @Transactional
    public DownloadLink downloadLink(UUID fileId, boolean inline) {
        StoredFile file = files.findById(fileId).filter(found -> found.getStatus() == FileStatus.AVAILABLE)
                .filter(this::mayRead).orElseThrow(FileService::notFound);
        Instant expiresAt = Instant.now().plus(properties.downloadUrlTtl());
        String url = storage.presignDownload(file.getBucket(), file.getObjectKey(), file.getFileName(),
                file.getContentType(), properties.downloadUrlTtl(), inline).toString();
        jdbc.update("""
                        insert into docs.file_access_log (id, file_id, user_id, action, client_ip, occurred_at)
                        values (?, ?, ?, 'DOWNLOAD_LINK_ISSUED', ?, ?)""",
                Ids.newId(), file.getId(), CurrentActor.userId().orElse(null),
                CurrentActor.clientIp().orElse(null), Timestamp.from(Instant.now()));
        return new DownloadLink(url, file.getFileName(), expiresAt);
    }

    @Override
    @Transactional(readOnly = true)
    public FileInfo requireUsable(UUID fileId, FilePurpose purpose, UUID tenantId) {
        return files.findById(fileId)
                .filter(file -> file.getStatus() == FileStatus.AVAILABLE)
                .filter(file -> file.getPurpose() == purpose)
                .filter(file -> java.util.Objects.equals(file.getTenantId(), tenantId))
                .map(StoredFile::info)
                .orElseThrow(() -> new BusinessException("FILE_NOT_USABLE", HttpStatus.BAD_REQUEST,
                        "Upload the file again: it is missing, unfinished or belongs elsewhere"));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FileInfo> find(UUID fileId) {
        return files.findById(fileId).filter(file -> file.getStatus() == FileStatus.AVAILABLE)
                .map(StoredFile::info);
    }

    /**
     * Stores a file the server generated (a PDF from a template), for the given company or for none.
     * The caller is recorded as its creator; who may download it follows the purpose's rules.
     */
    @Transactional
    public FileInfo storeGenerated(FilePurpose purpose, UUID tenantId, String rawFileName, String contentType,
            byte[] bytes) {
        PurposeRule rule = rule(purpose);
        StoredFile file = StoredFile.generated(purpose, tenantId, storageProperties.bucket(rule.bucket()),
                cleanName(rawFileName), contentType, bytes.length, Caller.requireUserId(), Instant.now());
        storage.put(file.getBucket(), file.getObjectKey(), bytes, contentType);
        files.save(file);
        return file.info();
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] read(UUID fileId) {
        StoredFile file = files.findById(fileId).filter(found -> found.getStatus() == FileStatus.AVAILABLE)
                .orElseThrow(FileService::notFound);
        if (file.getSizeBytes() > MAX_BYTES) {
            throw new BusinessException("FILE_TOO_LARGE_TO_PROCESS", HttpStatus.CONTENT_TOO_LARGE,
                    "The file is too large to process here (over " + (MAX_BYTES / 1024 / 1024) + " MB)");
        }
        return storage.read(file.getBucket(), file.getObjectKey());
    }

    @Override
    @Transactional
    public FileInfo store(String fileName, String contentType, byte[] bytes) {
        return storeGenerated(FilePurpose.ANONYMISED_DRAWING, null, fileName, contentType, bytes);
    }

    /** Cancels uploads left unfinished past their time limit, so storage keeps no orphan parts. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    @Transactional
    public void abortExpiredUploads() {
        for (StoredFile file : files.findTop100ByStatusAndUploadExpiresAtBefore(FileStatus.UPLOADING,
                Instant.now())) {
            try {
                storage.abortMultipartUpload(file.getBucket(), file.getObjectKey(), file.getUploadId());
                file.aborted();
            } catch (RuntimeException failure) {
                log.warn("Could not abort expired upload {}: {}", file.getId(), failure.getMessage());
            }
        }
    }

    private boolean mayRead(StoredFile file) {
        PurposeRule rule = rule(file.getPurpose());
        if (file.getTenantId() != null && rule.audience() != null
                && file.getTenantId().equals(Caller.tenantOf(rule.audience()))) {
            return true;
        }
        return Caller.isStaff() && Caller.hasAnyPermission(rule.readPermissions());
    }

    private Map<Integer, UploadedPart> goodParts(StoredFile file) {
        return storage.listParts(file.getBucket(), file.getObjectKey(), file.getUploadId()).stream()
                .filter(part -> part.partNumber() >= 1 && part.partNumber() <= file.getPartCount())
                .filter(part -> part.size() == file.expectedPartSize(part.partNumber()))
                .collect(Collectors.toMap(UploadedPart::partNumber, Function.identity(), (a, b) -> b));
    }

    private StoredFile uploading(UUID fileId) {
        StoredFile file = ownUpload(fileId);
        requireUploading(file);
        return file;
    }

    private static void requireUploading(StoredFile file) {
        if (file.getStatus() != FileStatus.UPLOADING || file.getUploadExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("UPLOAD_CLOSED", HttpStatus.CONFLICT,
                    "This upload is closed. Start the upload again");
        }
    }

    /** Only the person who started an upload may continue, finish or cancel it. */
    private StoredFile ownUpload(UUID fileId) {
        UUID caller = Caller.requireUserId();
        return files.findById(fileId).filter(file -> file.getUploadedBy().equals(caller))
                .orElseThrow(FileService::notFound);
    }

    private PurposeRule rule(FilePurpose purpose) {
        PurposeRule rule = properties.purposes() == null ? null : properties.purposes().get(purpose);
        if (rule == null) {
            throw new BusinessException("FILE_PURPOSE_UNKNOWN", HttpStatus.BAD_REQUEST, "Uploads are not open for "
                    + purpose);
        }
        return rule;
    }

    private static UploadSession session(StoredFile file, List<Integer> uploadedParts) {
        return new UploadSession(file.getId(), file.getStatus().name(), file.getFileName(), file.getSizeBytes(),
                file.getPartSize(), file.getPartCount(), uploadedParts, file.getUploadExpiresAt());
    }

    private static boolean isSha256(String value) {
        if (value == null) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(value).length == 32;
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
    }

    static String cleanName(String raw) {
        String name = raw == null ? "" : raw.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").trim();
        if (name.isEmpty()) {
            name = "file";
        }
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }

    private static String describeTypes(List<String> types) {
        return types.stream().map(type -> switch (type) {
            case "application/pdf" -> "PDF";
            case "image/jpeg" -> "JPG";
            case "image/png" -> "PNG";
            default -> type;
        }).collect(Collectors.joining(", "));
    }

    private static BusinessException notFound() {
        return new BusinessException("FILE_NOT_FOUND", HttpStatus.NOT_FOUND, "File not found");
    }

    @Schema(requiredProperties = {"fileId", "status", "fileName", "sizeBytes", "partSize", "partCount",
            "uploadedParts", "expiresAt"})
    record UploadSession(UUID fileId, String status, String fileName, long sizeBytes, long partSize, int partCount,
            List<Integer> uploadedParts, Instant expiresAt) {
    }

    @Schema(requiredProperties = {"partNumber", "url", "headers", "expiresAt"})
    record PartUpload(int partNumber, String url, Map<String, String> headers, Instant expiresAt) {
    }

    @Schema(requiredProperties = {"url", "fileName", "expiresAt"})
    record DownloadLink(String url, String fileName, Instant expiresAt) {
    }
}
