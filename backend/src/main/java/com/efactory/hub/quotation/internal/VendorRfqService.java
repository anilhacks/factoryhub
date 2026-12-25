package com.efactory.hub.quotation.internal;

import com.efactory.hub.anonymisation.ReleasedDrawings;
import com.efactory.hub.anonymisation.ReleasedDrawings.ReleasedFile;
import com.efactory.hub.anonymisation.ReleasedDrawings.ReleasedSet;
import com.efactory.hub.documents.FileContents;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.Watermarks;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.quotation.VendorQuoteSubmitted;
import com.efactory.hub.quotation.internal.QuotationViews.QuoteView;
import com.efactory.hub.quotation.internal.QuotationViews.VendorQuoteInput;
import com.efactory.hub.quotation.internal.QuotationViews.VendorQuoteLineInput;
import com.efactory.hub.quotation.internal.QuotationViews.VendorRfqDetail;
import com.efactory.hub.quotation.internal.QuotationViews.VendorRfqFile;
import com.efactory.hub.quotation.internal.QuotationViews.VendorRfqPart;
import com.efactory.hub.quotation.internal.QuotationViews.VendorRfqSummary;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.VendorPart;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The vendor's side of an RFQ (ST-17.3, ST-17.4, ST-15.5): the inbox by Ref No., anonymised drawings that are
 * watermarked and logged on download, and the quote. Nothing here carries client data (FR-CF-01).
 */
@Service
class VendorRfqService {

    private static final DateTimeFormatter STAMP_TIME = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm", Locale.ROOT);

    private final VendorInviteRepository invites;
    private final VendorQuoteRepository quotes;
    private final VendorQuoteLineRepository lines;
    private final QuoteReader quoteReader;
    private final RfqQuoting quoting;
    private final ReleasedDrawings released;
    private final VendorDirectory vendors;
    private final FileContents contents;
    private final Watermarks watermarks;
    private final UserDirectory users;
    private final NotificationSender notifications;
    private final AuditTrail audit;
    private final ApplicationEventPublisher events;
    private final JdbcTemplate jdbc;
    private final QuotationProperties properties;
    private final String vendorInbox;

    VendorRfqService(VendorInviteRepository invites, VendorQuoteRepository quotes, VendorQuoteLineRepository lines,
            QuoteReader quoteReader, RfqQuoting quoting, ReleasedDrawings released, VendorDirectory vendors,
            FileContents contents, Watermarks watermarks, UserDirectory users, NotificationSender notifications,
            AuditTrail audit, ApplicationEventPublisher events, JdbcTemplate jdbc, QuotationProperties properties,
            @Value("${factoryhub.inbox.vendor-management}") String vendorInbox) {
        this.invites = invites;
        this.quotes = quotes;
        this.lines = lines;
        this.quoteReader = quoteReader;
        this.quoting = quoting;
        this.released = released;
        this.vendors = vendors;
        this.contents = contents;
        this.watermarks = watermarks;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
        this.events = events;
        this.jdbc = jdbc;
        this.properties = properties;
        this.vendorInbox = vendorInbox;
    }

    /** A downloaded drawing. */
    record Download(String fileName, String contentType, byte[] bytes) {
    }

    // ---- Inbox (ST-17.3) ------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<VendorRfqSummary> list() {
        UUID vendorId = requireVendor();
        Instant now = Instant.now();
        List<VendorRfqSummary> result = new ArrayList<>();
        for (VendorInvite invite : invites.findByVendorIdOrderByInvitedAtDesc(vendorId)) {
            String refNo = released.refNo(invite.getRfqId()).orElse(null);
            if (refNo == null) {
                continue;
            }
            Instant quotedAt = quotes.findByInviteId(invite.getId()).map(VendorQuote::getSubmittedAt).orElse(null);
            result.add(new VendorRfqSummary(refNo, invite.getStatus().name(), invite.getDueAt(),
                    invite.getInvitedAt(), quoting.vendorParts(invite.getRfqId()).size(), invite.isOutdated(),
                    editable(invite, now), quotedAt));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public VendorRfqDetail detail(String refNo) {
        UUID vendorId = requireVendor();
        VendorInvite invite = invite(vendorId, refNo);
        List<VendorPart> parts = quoting.vendorParts(invite.getRfqId());
        boolean open = invite.open();
        ReleasedSet set = open ? released.latest(invite.getRfqId()).orElse(null) : null;
        Map<UUID, List<VendorRfqFile>> filesByPart = new HashMap<>();
        if (set != null) {
            for (ReleasedFile file : set.files()) {
                parts.stream().filter(part -> part.fileIds().contains(file.sourceFileId())).findFirst()
                        .ifPresent(part -> filesByPart.computeIfAbsent(part.partId(), id -> new ArrayList<>())
                                .add(fileView(file.file())));
            }
        }
        Instant now = Instant.now();
        QuoteView quote = quoteReader.byInvite(List.of(invite.getId()), parts).get(invite.getId());
        return new VendorRfqDetail(released.refNo(invite.getRfqId()).orElseThrow(), invite.getStatus().name(),
                invite.getDueAt(), invite.getInstructions(), invite.getInvitedAt(), invite.isOutdated(),
                invite.getOutdatedNote(), editable(invite, now),
                invite.getStatus() == VendorInvite.Status.INVITED && now.isBefore(invite.getDueAt()), set != null,
                invite.getDeclinedReason(),
                parts.stream().map(part -> new VendorRfqPart(part.partId(), part.label(), part.revision(),
                        part.description(), part.quantity(), part.material(), part.tolerance(),
                        filesByPart.getOrDefault(part.partId(), List.of()))).toList(),
                quote);
    }

    private static VendorRfqFile fileView(FileInfo file) {
        return new VendorRfqFile(file.id(), file.fileName(), file.contentType(), file.sizeBytes(),
                Watermarks.STAMPABLE.contains(file.contentType()));
    }

    // ---- Quote (ST-17.4) ------------------------------------------------------------------------------

    @Transactional
    public VendorRfqDetail quote(String refNo, VendorQuoteInput input) {
        UUID vendorId = requireVendor();
        VendorInvite invite = invite(vendorId, refNo);
        requireEditable(invite);
        List<VendorPart> parts = quoting.vendorParts(invite.getRfqId());
        Map<UUID, VendorPart> partById = parts.stream().collect(Collectors.toMap(VendorPart::partId, part -> part));
        Set<UUID> seen = new LinkedHashSet<>();
        for (VendorQuoteLineInput line : input.lines()) {
            if (!partById.containsKey(line.partId()) || !seen.add(line.partId())) {
                throw new BusinessException("QUOTE_PART_UNKNOWN", HttpStatus.BAD_REQUEST,
                        "Quote each part of the RFQ once");
            }
        }
        List<String> missing = parts.stream().filter(part -> !seen.contains(part.partId())).map(VendorPart::label)
                .toList();
        if (!missing.isEmpty()) {
            throw new BusinessException("QUOTE_INCOMPLETE", HttpStatus.BAD_REQUEST, "Quote every part, or mark it "
                    + "as not possible: " + String.join(", ", missing), Map.of("missing", missing));
        }
        VendorQuote quote = quotes.findByInviteId(invite.getId()).orElseGet(() -> new VendorQuote(invite.getId()));
        Map<String, Object> before = quote.getVersion() == null ? null : quoteAudit(quote);
        quote.submit(clean(input.remarks()), Caller.requireUserId(), Instant.now());
        quotes.saveAndFlush(quote);
        lines.deleteByQuoteId(quote.getId());
        for (VendorQuoteLineInput line : input.lines()) {
            VendorQuoteLine.Feasibility feasibility = feasibility(line.feasibility());
            boolean makes = feasibility != VendorQuoteLine.Feasibility.CANNOT_MAKE;
            if (makes && (line.unitPrice() == null || line.leadTimeDays() == null)) {
                throw new BusinessException("QUOTE_LINE_INCOMPLETE", HttpStatus.BAD_REQUEST, "Give the price per "
                        + "unit and the lead time for " + partById.get(line.partId()).label());
            }
            lines.save(new VendorQuoteLine(quote.getId(), line.partId(), partById.get(line.partId()).revision(),
                    feasibility, makes ? line.unitPrice() : null, makes ? line.leadTimeDays() : null,
                    clean(line.remarks())));
        }
        lines.flush();
        invite.quoted();
        invites.save(invite);
        audit.record("VENDOR_QUOTE_SUBMITTED", "vendor_quote", quote.getId(), vendorId, before, quoteAudit(quote));
        String ref = released.refNo(invite.getRfqId()).orElseThrow();
        events.publishEvent(new VendorQuoteSubmitted(invite.getRfqId(), vendorId, invite.getId(), ref,
                quote.getEdition()));
        VendorCandidate vendor = vendors.candidate(vendorId).orElseThrow();
        quoting.tellEngineering(invite.getRfqId(), "Vendor quote on " + ref + ": " + vendor.companyName(),
                vendor.companyName() + " (" + vendor.vendorNumber() + ") " + (quote.getEdition() == 1 ? "submitted"
                        : "changed") + " its quote on " + ref + ". Compare the quotes in the RFQ's Vendors panel.");
        return detail(refNo);
    }

    @Transactional
    public VendorRfqDetail decline(String refNo, String reason) {
        UUID vendorId = requireVendor();
        VendorInvite invite = invite(vendorId, refNo);
        if (invite.getStatus() != VendorInvite.Status.INVITED || !Instant.now().isBefore(invite.getDueAt())) {
            throw new BusinessException("RFQ_NOT_DECLINABLE", HttpStatus.CONFLICT,
                    "Only an RFQ you have not quoted can be declined, before its due date");
        }
        Map<String, Object> before = invite.auditView();
        invite.decline(reason.trim());
        invites.save(invite);
        audit.record("VENDOR_RFQ_DECLINED", "vendor_invite", invite.getId(), vendorId, before, invite.auditView());
        VendorCandidate vendor = vendors.candidate(vendorId).orElseThrow();
        String ref = released.refNo(invite.getRfqId()).orElseThrow();
        quoting.tellEngineering(invite.getRfqId(), "Vendor declined " + ref + ": " + vendor.companyName(),
                vendor.companyName() + " (" + vendor.vendorNumber() + ") will not quote " + ref + ": "
                        + reason.trim());
        return detail(refNo);
    }

    // ---- Downloads (ST-15.5) --------------------------------------------------------------------------

    /**
     * A released drawing of the RFQ, watermarked with the Vendor ID and the time when it is a PDF or image
     * (D-50). Every download is logged; many in a short time alert vendor management.
     */
    @Transactional
    public Download download(String refNo, UUID fileId) {
        UUID vendorId = requireVendor();
        VendorInvite invite = invite(vendorId, refNo);
        if (!invite.open()) {
            throw new BusinessException("RFQ_CLOSED_FOR_VENDOR", HttpStatus.CONFLICT,
                    "Drawings are available while the RFQ is open to you");
        }
        FileInfo file = released.latest(invite.getRfqId()).stream().flatMap(set -> set.files().stream())
                .map(ReleasedFile::file).filter(candidate -> candidate.id().equals(fileId)).findFirst()
                .orElseThrow(() -> new BusinessException("FILE_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "No such drawing on this RFQ"));
        VendorCandidate vendor = vendors.candidate(vendorId).orElseThrow();
        byte[] bytes = contents.read(fileId);
        boolean stamp = Watermarks.STAMPABLE.contains(file.contentType());
        if (stamp) {
            String text = (vendor.vendorNumber() == null ? "Vendor " + vendorId : vendor.vendorNumber()) + " - "
                    + STAMP_TIME.format(Instant.now().atZone(QuotationService.INDIA)) + " IST";
            bytes = watermarks.stamp(bytes, file.contentType(), text);
        }
        UUID userId = Caller.requireUserId();
        Instant now = Instant.now();
        jdbc.update("""
                        insert into quote.vendor_download (id, invite_id, vendor_id, user_id, file_id, watermarked,
                            client_ip, downloaded_at) values (?, ?, ?, ?, ?, ?, ?, ?)""",
                Ids.newId(), invite.getId(), vendorId, userId, fileId, stamp, CurrentActor.clientIp().orElse(null),
                Timestamp.from(now));
        Integer recent = jdbc.queryForObject("""
                        select count(*) from quote.vendor_download where user_id = ? and downloaded_at > ?""",
                Integer.class, userId, Timestamp.from(now.minus(properties.bulkDownload().within())));
        if (recent != null && recent == properties.bulkDownload().count()) {
            alertBulkDownload(vendor, userId, recent);
        }
        return new Download(file.fileName(), file.contentType(), bytes);
    }

    private void alertBulkDownload(VendorCandidate vendor, UUID userId, int count) {
        String person = users.find(userId).map(contact -> contact.displayName() + " (" + contact.email() + ")")
                .orElse("A user");
        String subject = "Bulk drawing download: " + vendor.companyName();
        String body = person + " of " + vendor.companyName() + " (" + vendor.vendorNumber() + ") downloaded "
                + count + " drawings within " + properties.bulkDownload().within().toMinutes() + " minutes. "
                + "Check that this is expected; the download log is on each RFQ's Vendors panel.";
        audit.recordSystem("VENDOR_BULK_DOWNLOAD", "vendor", vendor.id(), vendor.id(), null,
                Map.of("userId", userId, "downloads", count));
        Set<String> to = new LinkedHashSet<>();
        to.add(vendorInbox);
        users.activeStaffWithPermission(Permissions.VENDOR_MANAGE).forEach(contact -> to.add(contact.email()));
        to.forEach(address -> AfterCommit.run(() -> notifications.send(new EmailMessage(address, subject, body))));
    }

    // ---- Rules ----------------------------------------------------------------------------------------

    /** The caller's vendor, which must hold rfq:quote and still be allowed RFQs. */
    private UUID requireVendor() {
        UUID vendorId = Caller.requireTenant(Audience.VENDOR);
        Caller.requirePermission(Permissions.RFQ_QUOTE);
        if (!vendors.mayReceiveRfqs(vendorId)) {
            throw new BusinessException("VENDOR_NOT_APPROVED", HttpStatus.FORBIDDEN,
                    "RFQs are open to active vendors only");
        }
        return vendorId;
    }

    /** The vendor's own invite to the RFQ with this Ref No.; RFQ_NOT_FOUND otherwise, never another's. */
    private VendorInvite invite(UUID vendorId, String refNo) {
        return released.rfqByRef(refNo).flatMap(rfqId -> invites.findByRfqIdAndVendorId(rfqId, vendorId))
                .orElseThrow(() -> new BusinessException("RFQ_NOT_FOUND", HttpStatus.NOT_FOUND, "RFQ not found"));
    }

    private boolean editable(VendorInvite invite, Instant now) {
        return invite.open() && now.isBefore(invite.getDueAt())
                && "SENT_TO_VENDORS".equals(quoting.status(invite.getRfqId()));
    }

    private void requireEditable(VendorInvite invite) {
        if (!editable(invite, Instant.now())) {
            throw new BusinessException("QUOTE_CLOSED", HttpStatus.CONFLICT, invite.open()
                    ? "The due date has passed: the quote can no longer be changed"
                    : "This RFQ is no longer open to you");
        }
    }

    private static VendorQuoteLine.Feasibility feasibility(String value) {
        try {
            return VendorQuoteLine.Feasibility.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new BusinessException("FEASIBILITY_UNKNOWN", HttpStatus.BAD_REQUEST,
                    "Feasibility is CAN_MAKE, CAN_MAKE_WITH_CHANGES or CANNOT_MAKE");
        }
    }

    private Map<String, Object> quoteAudit(VendorQuote quote) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("inviteId", quote.getInviteId());
        view.put("edition", quote.getEdition());
        view.put("remarks", quote.getRemarks());
        view.put("lines", lines.findByQuoteIdIn(List.of(quote.getId())).stream().map(VendorQuoteLine::auditView)
                .toList());
        return view;
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
