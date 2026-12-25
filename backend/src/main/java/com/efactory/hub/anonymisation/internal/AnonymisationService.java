package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.anonymisation.DrawingsReleased;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.AnonymisationView;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.AreaInput;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.AreaView;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.AnonymisationChecklistItem;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.PageSizeView;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.ReleaseView;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.SourceView;
import com.efactory.hub.documents.AnonymisedStore;
import com.efactory.hub.documents.DrawingPages;
import com.efactory.hub.documents.FileContents;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqDrawings;
import com.efactory.hub.rfq.RfqDrawings.RfqCard;
import com.efactory.hub.rfq.RfqDrawings.SourceFile;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Anonymises an RFQ's drawings and releases them to vendors (EP-15, FR-OR-04, FR-CF-01, FR-CF-03). Every original
 * file on the parts' current revisions is flattened by the server, replaced by a cleaned copy an engineer
 * uploaded, or marked "not for vendors"; the engineer confirms the checklist; a second engineer checks the
 * release when the setting is on (D-41). Only then does the rfq-drawings-released gate pass.
 */
@Service
class AnonymisationService {

    static final String WORKFLOW = "enquiry";
    static final String CHECK_TASK = "check-anonymisation";

    /** ST-15.3 checklist; every item must be confirmed by the preparing engineer. */
    static final Map<String, String> CHECKLIST = checklist();

    private final RfqDrawings drawings;
    private final AnonymisedFileRepository anonymised;
    private final ReleaseRepository releases;
    private final RefNumbers refs;
    private final AnonymisationSettingsStore settings;
    private final DrawingFlattener flattener;
    private final DrawingPages pageImages;
    private final FileContents contents;
    private final AnonymisedStore store;
    private final Files files;
    private final WorkflowEngine workflow;
    private final UserDirectory users;
    private final AuditTrail audit;
    private final NotificationSender notifications;
    private final ApplicationEventPublisher events;
    private final ReleaseGate releaseGate;

    AnonymisationService(RfqDrawings drawings, AnonymisedFileRepository anonymised, ReleaseRepository releases,
            RefNumbers refs, AnonymisationSettingsStore settings, DrawingFlattener flattener, DrawingPages pageImages, FileContents contents,
            AnonymisedStore store, Files files, WorkflowEngine workflow, UserDirectory users, AuditTrail audit,
            NotificationSender notifications, ApplicationEventPublisher events, ReleaseGate releaseGate) {
        this.drawings = drawings;
        this.anonymised = anonymised;
        this.releases = releases;
        this.refs = refs;
        this.settings = settings;
        this.flattener = flattener;
        this.pageImages = pageImages;
        this.contents = contents;
        this.store = store;
        this.files = files;
        this.workflow = workflow;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
        this.events = events;
        this.releaseGate = releaseGate;
    }

    private static Map<String, String> checklist() {
        Map<String, String> items = new LinkedHashMap<>();
        items.put("NAME_LOGO", "Client name and logo removed from every sheet and model");
        items.put("ADDRESS_CONTACT", "Client address, phone, email and people's names removed");
        items.put("PART_NUMBERS", "Client part, drawing and project numbers removed (vendors see P-01, P-02 ...)");
        items.put("TITLE_BLOCK", "Title block replaced with factoryHub's block and the Ref No.");
        items.put("METADATA", "File properties checked: author, company, file paths and comments");
        return items;
    }

    // ---- Reading ------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public AnonymisationView view(UUID rfqId) {
        requireStaff(Permissions.RFQ_VIEW);
        RfqCard rfq = drawings.rfq(rfqId);
        List<SourceFile> current = drawings.currentFiles(rfqId);
        Map<UUID, AnonymisedFile> done = done(rfqId);
        Set<UUID> currentIds = ids(current);
        List<Release> all = releases.findByRfqIdOrderByReleaseNoDesc(rfqId);
        Optional<Release> awaiting = all.stream()
                .filter(release -> release.getStatus() == Release.Status.AWAITING_CHECK).findFirst();
        boolean engineer = Caller.hasPermission(Permissions.RFQ_ENGINEER);
        List<String> missing = releaseMissing(rfq, current, done, awaiting.isPresent(), currentIds, all);
        UUID me = Caller.userId().orElse(null);
        return new AnonymisationView(rfqId, refs.find(rfqId).orElse(null), rfq.inEngineering(),
                current.stream().map(source -> source(source, done.get(source.file().id()))).toList(),
                CHECKLIST.entrySet().stream().map(item -> new AnonymisationChecklistItem(item.getKey(), item.getValue()))
                        .toList(),
                all.stream().map(release -> release(release, currentIds)).toList(),
                awaiting.map(release -> release(release, currentIds)).orElse(null),
                gate(rfqId).passed(), settings.secondCheckRequired(), missing,
                engineer && rfq.inEngineering() && awaiting.isEmpty(), engineer && missing.isEmpty(),
                engineer && awaiting.isPresent() && !Objects.equals(awaiting.get().getPreparedBy(), me));
    }

    @Transactional(readOnly = true)
    public List<PageSizeView> pages(UUID rfqId, UUID sourceFileId) {
        requireStaff(Permissions.RFQ_ENGINEER);
        SourceFile source = currentSource(rfqId, sourceFileId);
        requireFlattenable(source);
        return pageImages.sizes(contents.read(sourceFileId), source.file().contentType()).stream()
                .map(size -> new PageSizeView(size.width(), size.height())).toList();
    }

    @Transactional(readOnly = true)
    public byte[] pagePreview(UUID rfqId, UUID sourceFileId, int page) {
        requireStaff(Permissions.RFQ_ENGINEER);
        SourceFile source = currentSource(rfqId, sourceFileId);
        requireFlattenable(source);
        return pageImages.preview(contents.read(sourceFileId), source.file().contentType(), page);
    }

    // ---- Anonymising one file -----------------------------------------------------------------------

    /** The server makes the anonymised copy of a PDF or image: title block replaced, areas masked (ST-15.2). */
    @Transactional
    public AnonymisationView flatten(UUID rfqId, UUID sourceFileId, AreaInput titleBlockInput,
            List<AreaInput> maskInputs) {
        SourceFile source = editableSource(rfqId, sourceFileId);
        requireFlattenable(source);
        Area titleBlock = titleBlockInput == null ? null : new Area(0, titleBlockInput.x(), titleBlockInput.y(),
                titleBlockInput.width(), titleBlockInput.height());
        List<Area> masks = maskInputs.stream().map(mask -> new Area(mask.page() == null ? 1 : mask.page(), mask.x(),
                mask.y(), mask.width(), mask.height())).toList();
        if (titleBlock == null && masks.isEmpty()) {
            throw new BusinessException("NOTHING_MARKED", HttpStatus.BAD_REQUEST,
                    "Mark the title block, or at least one area to mask");
        }
        String refNo = refs.ensure(rfqId);
        byte[] flattened = flattener.flatten(contents.read(sourceFileId), source.file().contentType(), titleBlock,
                masks, List.of("factoryHub", "Ref No. " + refNo, "Part " + source.partLabel()));
        FileInfo copy = store.store(fileName(refNo, source, "pdf"), "application/pdf", flattened);
        AnonymisedFile row = row(rfqId, sourceFileId);
        Map<String, Object> before = row.getMethod() == null ? null : row.auditView();
        row.flattened(copy.id(), titleBlock == null ? null : titleBlock.format(), Area.formatAll(masks));
        anonymised.save(row);
        withdrawRelease(rfqId);
        audit.record("DRAWING_ANONYMISED", "rfq", rfqId, drawings.rfq(rfqId).customerId(), before, row.auditView());
        return view(rfqId);
    }

    /** An engineer's cleaned copy of a DWG, DXF, STEP or other file is checked into the anonymised bucket. */
    @Transactional
    public AnonymisationView cleanedCopy(UUID rfqId, UUID sourceFileId, UUID uploadId) {
        SourceFile source = editableSource(rfqId, sourceFileId);
        FileInfo upload = files.requireUsable(uploadId, FilePurpose.ANONYMISATION_SOURCE, null);
        String refNo = refs.ensure(rfqId);
        FileInfo copy = store.store(fileName(refNo, source, extension(upload.fileName())), upload.contentType(),
                contents.read(upload.id()));
        AnonymisedFile row = row(rfqId, sourceFileId);
        Map<String, Object> before = row.getMethod() == null ? null : row.auditView();
        row.cleaned(copy.id());
        anonymised.save(row);
        withdrawRelease(rfqId);
        audit.record("DRAWING_ANONYMISED", "rfq", rfqId, drawings.rfq(rfqId).customerId(), before, row.auditView());
        return view(rfqId);
    }

    /** A file vendors do not need (an internal note, a costing sheet) is kept from them, with a reason. */
    @Transactional
    public AnonymisationView exclude(UUID rfqId, UUID sourceFileId, String reason) {
        SourceFile source = editableSource(rfqId, sourceFileId);
        if ("DRAWING_2D".equals(source.kind())) {
            throw new BusinessException("DRAWING_REQUIRED", HttpStatus.CONFLICT,
                    "A 2D drawing cannot be kept from vendors: anonymise it");
        }
        AnonymisedFile row = row(rfqId, sourceFileId);
        Map<String, Object> before = row.getMethod() == null ? null : row.auditView();
        row.excluded(reason.trim());
        anonymised.save(row);
        withdrawRelease(rfqId);
        audit.record("DRAWING_EXCLUDED", "rfq", rfqId, drawings.rfq(rfqId).customerId(), before, row.auditView());
        return view(rfqId);
    }

    /** Starts a file over. */
    @Transactional
    public AnonymisationView reset(UUID rfqId, UUID sourceFileId) {
        editableSource(rfqId, sourceFileId);
        anonymised.findByRfqIdAndSourceFileId(rfqId, sourceFileId).ifPresent(row -> {
            audit.record("DRAWING_ANONYMISATION_RESET", "rfq", rfqId, drawings.rfq(rfqId).customerId(),
                    row.auditView(), null);
            anonymised.delete(row);
            withdrawRelease(rfqId);
        });
        return view(rfqId);
    }

    // ---- Release and second check (ST-15.3) -----------------------------------------------------------

    @Transactional
    public AnonymisationView release(UUID rfqId, List<String> checklist) {
        requireStaff(Permissions.RFQ_ENGINEER);
        RfqCard rfq = drawings.rfq(rfqId);
        List<SourceFile> current = drawings.currentFiles(rfqId);
        Set<UUID> currentIds = ids(current);
        List<Release> all = releases.findByRfqIdOrderByReleaseNoDesc(rfqId);
        boolean awaiting = all.stream().anyMatch(release -> release.getStatus() == Release.Status.AWAITING_CHECK);
        List<String> missing = releaseMissing(rfq, current, done(rfqId), awaiting, currentIds, all);
        if (!missing.isEmpty()) {
            throw new BusinessException("RELEASE_NOT_READY", HttpStatus.CONFLICT,
                    "The drawings cannot be released yet", Map.of("missing", missing));
        }
        List<String> confirmed = checklist.stream().map(item -> item.trim().toUpperCase(Locale.ROOT)).distinct()
                .toList();
        List<String> unconfirmed = CHECKLIST.keySet().stream().filter(code -> !confirmed.contains(code))
                .map(CHECKLIST::get).toList();
        if (!unconfirmed.isEmpty()) {
            throw new BusinessException("CHECKLIST_INCOMPLETE", HttpStatus.BAD_REQUEST,
                    "Confirm every checklist item before releasing", Map.of("missing", unconfirmed));
        }
        UUID me = Caller.requireUserId();
        Instant now = Instant.now();
        int next = all.stream().mapToInt(Release::getReleaseNo).max().orElse(0) + 1;
        Release release = new Release(rfqId, next, List.copyOf(CHECKLIST.keySet()), currentIds, me, now);
        String refNo = refs.ensure(rfqId);
        if (settings.secondCheckRequired()) {
            releases.save(release);
            workflow.openTask(WORKFLOW, ref(rfq, refNo), CHECK_TASK, "Check anonymised drawings",
                    Permissions.RFQ_ENGINEER, Duration.ofDays(1), List.of("FACTORY_HUB_ADMIN"));
            audit.record("DRAWINGS_RELEASE_PREPARED", "rfq", rfqId, rfq.customerId(), null, release.auditView());
        } else {
            release.release(null, now, null);
            releases.save(release);
            audit.record("DRAWINGS_RELEASED", "rfq", rfqId, rfq.customerId(), null, release.auditView());
            events.publishEvent(new DrawingsReleased(rfqId, refNo, next));
        }
        return view(rfqId);
    }

    /** A second engineer approves the release (FR-CF-03); the preparer cannot check their own work. */
    @Transactional(noRollbackFor = BusinessException.class)
    public AnonymisationView approve(UUID rfqId, UUID releaseId, String note) {
        Release release = awaitingCheck(rfqId, releaseId);
        RfqCard rfq = drawings.rfq(rfqId);
        if (!release.sourceFiles().equals(drawings.currentFileIds(rfqId))) {
            release.withdraw("The RFQ's files changed before the check");
            workflow.closeTasks(rfqId, CHECK_TASK, "Files changed");
            throw new BusinessException("RELEASE_OUTDATED", HttpStatus.CONFLICT,
                    "The RFQ's files changed after this release was prepared: anonymise and release again");
        }
        Map<String, Object> before = release.auditView();
        release.release(Caller.requireUserId(), Instant.now(), clean(note));
        workflow.closeTasks(rfqId, CHECK_TASK, "Released");
        String refNo = refs.ensure(rfqId);
        audit.record("DRAWINGS_RELEASED", "rfq", rfqId, rfq.customerId(), before, release.auditView());
        events.publishEvent(new DrawingsReleased(rfqId, refNo, release.getReleaseNo()));
        tellPreparer(release, "Drawings released: " + refNo, "The anonymised drawings of " + refNo + " (release "
                + release.getReleaseNo() + ") passed the second check and are released for vendor RFQs.");
        return view(rfqId);
    }

    /** The second engineer returns the release with what must be fixed. */
    @Transactional
    public AnonymisationView reject(UUID rfqId, UUID releaseId, String note) {
        Release release = awaitingCheck(rfqId, releaseId);
        String reason = clean(note);
        if (reason == null) {
            throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST, "Say what must be fixed");
        }
        Map<String, Object> before = release.auditView();
        release.reject(Caller.requireUserId(), Instant.now(), reason);
        workflow.closeTasks(rfqId, CHECK_TASK, "Returned");
        audit.record("DRAWINGS_RELEASE_REJECTED", "rfq", rfqId, drawings.rfq(rfqId).customerId(), before,
                release.auditView());
        String refNo = refs.find(rfqId).orElse("the RFQ");
        tellPreparer(release, "Anonymised drawings returned: " + refNo, "The second check of " + refNo
                + " (release " + release.getReleaseNo() + ") found something to fix:\n\n" + reason);
        return view(rfqId);
    }

    // ---- The hard gate (FR-WF-02) ---------------------------------------------------------------------

    /** Passes when the latest release is RELEASED and still covers exactly the RFQ's current files. */
    public GateResult gate(UUID rfqId) {
        return releaseGate.check(rfqId);
    }

    // ---- Settings (FR-CF-03) --------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public boolean secondCheckRequired() {
        requireStaff(Permissions.RFQ_VIEW);
        return settings.secondCheckRequired();
    }

    @Transactional
    public boolean saveSecondCheckRequired(boolean required) {
        requireStaff(Permissions.MASTERS_MANAGE);
        boolean before = settings.secondCheckRequired();
        settings.secondCheckRequired(required);
        audit.record("ANONYMISATION_SETTING_CHANGED", "anon_setting", "SECOND_CHECK_REQUIRED", null,
                Map.of("secondCheckRequired", before), Map.of("secondCheckRequired", required));
        return required;
    }

    // ---- Helpers --------------------------------------------------------------------------------------

    private List<String> releaseMissing(RfqCard rfq, List<SourceFile> current, Map<UUID, AnonymisedFile> done,
            boolean awaiting, Set<UUID> currentIds, List<Release> all) {
        List<String> missing = new ArrayList<>();
        if (!rfq.inEngineering()) {
            missing.add("The RFQ must be in back office review");
            return missing;
        }
        if (awaiting) {
            missing.add("A release is waiting for its second check");
            return missing;
        }
        boolean upToDate = all.stream().filter(release -> release.getStatus() == Release.Status.RELEASED)
                .findFirst().map(release -> release.sourceFiles().equals(currentIds)).orElse(false);
        if (upToDate) {
            missing.add("The current drawings are already released");
            return missing;
        }
        if (current.stream().noneMatch(source -> "DRAWING_2D".equals(source.kind()))) {
            missing.add("At least one 2D drawing on the RFQ");
        }
        for (SourceFile source : current) {
            AnonymisedFile row = done.get(source.file().id());
            if (row == null || row.getMethod() == null) {
                missing.add(source.partLabel() + " " + label(source.kind()) + " (" + source.file().fileName()
                        + "): anonymise it or mark it not for vendors");
            }
        }
        return missing;
    }

    private Map<UUID, AnonymisedFile> done(UUID rfqId) {
        return anonymised.findByRfqId(rfqId).stream()
                .collect(Collectors.toMap(AnonymisedFile::getSourceFileId, Function.identity()));
    }

    private static Set<UUID> ids(List<SourceFile> sources) {
        return sources.stream().map(source -> source.file().id()).collect(Collectors.toSet());
    }

    private SourceView source(SourceFile source, AnonymisedFile row) {
        boolean handled = row != null && row.getMethod() != null;
        FileInfo copy = !handled || row.getAnonymisedFileId() == null ? null
                : files.find(row.getAnonymisedFileId()).orElse(null);
        AreaView titleBlock = !handled || row.getTitleBlock() == null ? null
                : areaView(Area.parse(0, row.getTitleBlock()));
        List<AreaView> masks = !handled ? List.of() : Area.parseAll(row.getMasks()).stream()
                .map(AnonymisationService::areaView).toList();
        return new SourceView(source.partId(), source.partLabel(), source.partName(), source.revision(),
                source.kind(), source.file(), handled ? row.getMethod().name() : "TO_DO",
                DrawingFlattener.FLATTENABLE.contains(source.file().contentType()), copy, titleBlock, masks,
                handled ? row.getExcludedReason() : null);
    }

    private ReleaseView release(Release release, Set<UUID> currentIds) {
        return new ReleaseView(release.getId(), release.getReleaseNo(), release.getStatus().name(),
                release.checklistItems().stream().map(code -> CHECKLIST.getOrDefault(code, code)).toList(),
                release.sourceFiles().size(), name(release.getPreparedBy()), release.getPreparedAt(),
                name(release.getCheckedBy()), release.getCheckedAt(), release.getCheckNote(),
                release.getReleasedAt(), release.getStatus() == Release.Status.RELEASED
                        && !release.sourceFiles().equals(currentIds));
    }

    private static AreaView areaView(Area area) {
        return new AreaView(area.page(), area.x(), area.y(), area.width(), area.height());
    }

    private SourceFile currentSource(UUID rfqId, UUID sourceFileId) {
        return drawings.currentFiles(rfqId).stream().filter(source -> source.file().id().equals(sourceFileId))
                .findFirst().orElseThrow(() -> new BusinessException("SOURCE_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "That file is not on the RFQ's current revisions"));
    }

    private static void requireFlattenable(SourceFile source) {
        if (!DrawingFlattener.FLATTENABLE.contains(source.file().contentType())) {
            throw new BusinessException("NOT_FLATTENABLE", HttpStatus.BAD_REQUEST,
                    "Only PDF, JPG and PNG files are anonymised here; upload a cleaned copy of this file");
        }
    }

    /** A current file the caller may anonymise now: an engineer, RFQ in engineering, no release awaiting check. */
    private SourceFile editableSource(UUID rfqId, UUID sourceFileId) {
        requireStaff(Permissions.RFQ_ENGINEER);
        RfqCard rfq = drawings.rfq(rfqId);
        if (!rfq.inEngineering()) {
            throw new BusinessException("RFQ_NOT_IN_ENGINEERING", HttpStatus.CONFLICT,
                    "Drawings are anonymised once the RFQ is in back office review");
        }
        if (releases.findByRfqIdOrderByReleaseNoDesc(rfqId).stream()
                .anyMatch(release -> release.getStatus() == Release.Status.AWAITING_CHECK)) {
            throw new BusinessException("RELEASE_AWAITING_CHECK", HttpStatus.CONFLICT,
                    "A release is waiting for its second check: approve or return it first");
        }
        return currentSource(rfqId, sourceFileId);
    }

    /**
     * Any change to a file's anonymisation after release withdraws the release, so vendors never get a copy
     * no one checked; the gate stays closed until the drawings are released again.
     */
    private void withdrawRelease(UUID rfqId) {
        // Every live release: an older one still RELEASED would otherwise hand vendors the changed, unchecked copy.
        releases.findByRfqIdOrderByReleaseNoDesc(rfqId).stream()
                .filter(release -> release.getStatus() == Release.Status.RELEASED)
                .forEach(release -> {
                    Map<String, Object> before = release.auditView();
                    release.withdraw("Anonymised files changed after release");
                    audit.record("DRAWINGS_RELEASE_WITHDRAWN", "rfq", rfqId, drawings.rfq(rfqId).customerId(), before,
                            release.auditView());
                });
    }

    private Release awaitingCheck(UUID rfqId, UUID releaseId) {
        requireStaff(Permissions.RFQ_ENGINEER);
        Release release = releases.findByIdAndRfqId(releaseId, rfqId).orElseThrow(() -> new BusinessException(
                "RELEASE_NOT_FOUND", HttpStatus.NOT_FOUND, "Release not found"));
        if (release.getStatus() != Release.Status.AWAITING_CHECK) {
            throw new BusinessException("RELEASE_NOT_AWAITING_CHECK", HttpStatus.CONFLICT,
                    "This release is not waiting for a check");
        }
        if (Objects.equals(release.getPreparedBy(), Caller.requireUserId())) {
            throw new BusinessException("SECOND_CHECK_BY_OTHER", HttpStatus.CONFLICT,
                    "Another engineer must check a release you prepared");
        }
        return release;
    }

    private AnonymisedFile row(UUID rfqId, UUID sourceFileId) {
        return anonymised.findByRfqIdAndSourceFileId(rfqId, sourceFileId)
                .orElseGet(() -> new AnonymisedFile(rfqId, sourceFileId));
    }

    private void tellPreparer(Release release, String subject, String body) {
        users.find(release.getPreparedBy()).ifPresent(person -> AfterCommit.run(() -> notifications.send(
                new EmailMessage(person.email(), subject, body))));
    }

    private static RecordRef ref(RfqCard rfq, String refNo) {
        return new RecordRef(rfq.id(), rfq.customerId(), refNo + " · " + (rfq.leadNumber() == null ? ""
                : rfq.leadNumber() + " · ") + rfq.title(), "/backoffice/leads/" + rfq.id());
    }

    /** Ref No., part and kind only: original file names often carry the client's name. */
    private static String fileName(String refNo, SourceFile source, String extension) {
        return refNo + "-" + source.partLabel() + "-" + shortKind(source.kind()) + "-"
                + source.file().id().toString().substring(source.file().id().toString().length() - 4) + "."
                + extension;
    }

    private static String shortKind(String kind) {
        return switch (kind) {
            case "DRAWING_2D" -> "DRG";
            case "MODEL_3D" -> "3D";
            case "BOM" -> "BOM";
            case "TOLERANCE_SPEC" -> "SPEC";
            default -> "DOC";
        };
    }

    private static String label(String kind) {
        return switch (kind) {
            case "DRAWING_2D" -> "2D drawing";
            case "MODEL_3D" -> "3D model";
            case "BOM" -> "BOM";
            case "TOLERANCE_SPEC" -> "tolerance spec";
            default -> "file";
        };
    }

    private static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String extension = dot < 0 ? "bin" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return extension.matches("[a-z0-9]{1,5}") ? extension : "bin";
    }

    private static void requireStaff(String permission) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(permission);
    }

    private String name(UUID userId) {
        return userId == null ? null : users.find(userId).map(UserDirectory.Contact::displayName).orElse(null);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
