package com.efactory.hub.documents.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.sync.ResponseTransformer;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.ChecksumAlgorithm;
import software.amazon.awssdk.services.s3.model.CompletedMultipartUpload;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.CORSRule;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchUploadException;
import software.amazon.awssdk.services.s3.model.ListPartsResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedUploadPartRequest;

import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** S3 adapter for the storage port (D-23): Amazon S3, or an S3-compatible server when an endpoint is set. */
class S3ObjectStorage implements ObjectStorage, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(S3ObjectStorage.class);

    private final S3Client client;
    private final S3Presigner presigner;

    S3ObjectStorage(StorageProperties properties) {
        Region region = Region.of(properties.region());
        AwsCredentialsProvider credentials = properties.accessKey() == null || properties.accessKey().isBlank()
                ? DefaultCredentialsProvider.builder().build()
                : StaticCredentialsProvider.create(AwsBasicCredentials.create(properties.accessKey(),
                        properties.secretKey()));
        S3Configuration s3 = S3Configuration.builder().pathStyleAccessEnabled(properties.pathStyle()).build();
        var clientBuilder = S3Client.builder()
                .region(region)
                .credentialsProvider(credentials)
                .serviceConfiguration(s3)
                // Checksums are sent only where this code asks for them, so S3-compatible servers work too.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED);
        var presignerBuilder = S3Presigner.builder().region(region).credentialsProvider(credentials)
                .serviceConfiguration(s3);
        if (properties.endpoint() != null && !properties.endpoint().isBlank()) {
            URI endpoint = URI.create(properties.endpoint());
            clientBuilder.endpointOverride(endpoint);
            presignerBuilder.endpointOverride(endpoint);
        }
        this.client = clientBuilder.build();
        this.presigner = presignerBuilder.build();
    }

    @Override
    public String startMultipartUpload(String bucket, String key, String contentType) {
        return client.createMultipartUpload(request -> request.bucket(bucket).key(key).contentType(contentType)
                .checksumAlgorithm(ChecksumAlgorithm.SHA256)).uploadId();
    }

    @Override
    public PresignedRequest presignPart(String bucket, String key, String uploadId, int partNumber, long length,
            String sha256Base64, Duration validFor) {
        PresignedUploadPartRequest presigned = presigner.presignUploadPart(request -> request
                .signatureDuration(validFor)
                .uploadPartRequest(part -> part.bucket(bucket).key(key).uploadId(uploadId).partNumber(partNumber)
                        .contentLength(length).checksumSHA256(sha256Base64)));
        Map<String, String> headers = new LinkedHashMap<>();
        presigned.signedHeaders().forEach((name, values) -> {
            String lower = name.toLowerCase(Locale.ROOT);
            // The browser sets these itself and refuses to let scripts set them.
            if (!lower.equals("host") && !lower.equals("content-length")) {
                headers.put(name, String.join(",", values));
            }
        });
        return new PresignedRequest(presigned.url(), headers);
    }

    @Override
    public List<UploadedPart> listParts(String bucket, String key, String uploadId) {
        List<UploadedPart> parts = new ArrayList<>();
        Integer marker = null;
        while (true) {
            Integer from = marker;
            ListPartsResponse page;
            try {
                page = client.listParts(request -> request.bucket(bucket).key(key).uploadId(uploadId)
                        .partNumberMarker(from));
            } catch (NoSuchUploadException gone) {
                return List.of();
            }
            page.parts().forEach(part -> parts.add(new UploadedPart(part.partNumber(), part.size(), part.eTag(),
                    part.checksumSHA256())));
            if (!Boolean.TRUE.equals(page.isTruncated()) || page.nextPartNumberMarker() == null) {
                return parts;
            }
            marker = page.nextPartNumberMarker();
        }
    }

    @Override
    public void completeMultipartUpload(String bucket, String key, String uploadId, List<UploadedPart> parts) {
        List<CompletedPart> completed = parts.stream()
                .map(part -> CompletedPart.builder().partNumber(part.partNumber()).eTag(part.eTag())
                        .checksumSHA256(part.sha256Base64()).build())
                .toList();
        client.completeMultipartUpload(request -> request.bucket(bucket).key(key).uploadId(uploadId)
                .multipartUpload(CompletedMultipartUpload.builder().parts(completed).build()));
    }

    @Override
    public void abortMultipartUpload(String bucket, String key, String uploadId) {
        try {
            client.abortMultipartUpload(request -> request.bucket(bucket).key(key).uploadId(uploadId));
        } catch (NoSuchUploadException alreadyGone) {
            log.debug("Upload {} for {} was already gone", uploadId, key);
        }
    }

    @Override
    public byte[] read(String bucket, String key) {
        return client.getObject(request -> request.bucket(bucket).key(key), ResponseTransformer.toBytes())
                .asByteArray();
    }

    @Override
    public byte[] readStart(String bucket, String key, int length) {
        return client.getObject(request -> request.bucket(bucket).key(key).range("bytes=0-" + (length - 1)),
                ResponseTransformer.toBytes()).asByteArray();
    }

    @Override
    public void delete(String bucket, String key) {
        client.deleteObject(request -> request.bucket(bucket).key(key));
    }

    @Override
    public void put(String bucket, String key, byte[] bytes, String contentType) {
        client.putObject(request -> request.bucket(bucket).key(key).contentType(contentType)
                .contentLength((long) bytes.length), software.amazon.awssdk.core.sync.RequestBody.fromBytes(bytes));
    }

    @Override
    public URL presignDownload(String bucket, String key, String fileName, String contentType, Duration validFor,
            boolean inline) {
        String disposition = (inline ? "inline" : "attachment") + "; filename=\"" + asciiName(fileName) + "\"; filename*=UTF-8''"
                + java.net.URLEncoder.encode(fileName, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
        return presigner.presignGetObject(request -> request.signatureDuration(validFor)
                .getObjectRequest(get -> get.bucket(bucket).key(key).responseContentDisposition(disposition)
                        .responseContentType(contentType))).url();
    }

    @Override
    public void ensureBucket(String bucket, String allowedOrigin) {
        try {
            client.headBucket(request -> request.bucket(bucket));
        } catch (NoSuchBucketException missing) {
            client.createBucket(request -> request.bucket(bucket));
            log.info("Created storage bucket {}", bucket);
        } catch (S3Exception other) {
            if (other.statusCode() != 404) {
                throw other;
            }
            client.createBucket(request -> request.bucket(bucket));
            log.info("Created storage bucket {}", bucket);
        }
        if (allowedOrigin == null || allowedOrigin.isBlank()) {
            return;
        }
        try {
            CORSRule rule = CORSRule.builder().allowedOrigins(allowedOrigin).allowedMethods("PUT", "GET")
                    .allowedHeaders("*").exposeHeaders("ETag").maxAgeSeconds(3600).build();
            client.putBucketCors(request -> request.bucket(bucket).corsConfiguration(cors -> cors.corsRules(rule)));
        } catch (S3Exception unsupported) {
            log.warn("Could not set CORS on bucket {}: {}", bucket, unsupported.getMessage());
        }
    }

    private static String asciiName(String fileName) {
        return fileName.replaceAll("[^A-Za-z0-9._ -]", "_");
    }

    @Override
    public void close() {
        presigner.close();
        client.close();
    }
}
