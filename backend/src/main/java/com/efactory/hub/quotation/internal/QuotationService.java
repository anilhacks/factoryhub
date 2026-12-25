package com.efactory.hub.quotation.internal;

import com.efactory.hub.anonymisation.ReleasedDrawings;
import com.efactory.hub.anonymisation.ReleasedDrawings.ReleasedSet;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.quotation.internal.QuotationViews.PartSelectionInput;
import com.efactory.hub.quotation.internal.QuotationViews.QuoteLineView;
import com.efactory.hub.quotation.internal.QuotationViews.QuoteView;
import com.efactory.hub.quotation.internal.QuotationViews.RfqVendorCandidate;
import com.efactory.hub.quotation.internal.QuotationViews.RfqVendorInvite;
import com.efactory.hub.quotation.internal.QuotationViews.RfqVendorPanel;
import com.efactory.hub.quotation.internal.QuotationViews.RfqVendorPart;
import com.efactory.hub.quotation.internal.QuotationViews.RfqVendorSelection;
import com.efactory.hub.quotation.internal.QuotationViews.VendorInviteInput;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqDrawings;
import com.efactory.hub.rfq.RfqDrawings.RfqCard;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.VendorPart;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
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
 * Sending an RFQ to vendors and deciding on their quotes (ST-17.1, ST-17.2, ST-17.5). Staff only; vendors are
 * named here but never to the customer (FR-CF-02). Every change is audit-logged.
 */
@Service
class QuotationService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final Set<String> INVITABLE = Set.of("IN_REVIEW", "SENT_TO_VENDORS");
    /** A vendor can be chosen per part while vendors quote and while the client's quotation is revised (EP-18). */
    private static final Set<String> CHOOSABLE = Set.of("SENT_TO_VENDORS", "QUOTED", "FOLLOW_UP");

    private final RfqDrawings rfqs;
    private final RfqQuoting quoting;
    private final ReleasedDrawings released;
    private final VendorDirectory vendors;
    private final VendorOnboarding onboarding;
    private final VendorInviteRepository invites;
    private final QuoteReader quoteReader;
    private final WorkflowEngine workflow;
    private final UserDirectory users;
    private final AuditTrail audit;
    private final JdbcTemplate jdbc;

    QuotationService(RfqDrawings rfqs, RfqQuoting quoting, ReleasedDrawings released, VendorDirectory vendors,
            VendorOnboarding onboarding, VendorInviteRepository invites, QuoteReader quoteReader,
            WorkflowEngine workflow, UserDirectory users, AuditTrail audit, JdbcTemplate jdbc) {
        this.rfqs = rfqs;
        this.quoting = quoting;
        this.released = released;
        this.vendors = vendors;
        this.onboarding = onboarding;
        this.invites = invites;
        this.quoteReader = quoteReader;
        this.workflow = workflow;
        this.users = users;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    // ---- Panel ----------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public RfqVendorPanel panel(UUID rfqId) {
        RfqCard rfq = staffRfq(rfqId);
        List<VendorPart> parts = quoting.vendorParts(rfqId);
        List<String> required = parts.stream().flatMap(part -> part.requiredSkills().stream()).distinct().toList();
        List<VendorInvite> rows = invites.findByRfqIdOrderByInvitedAt(rfqId);
        Set<UUID> invitedVendors = rows.stream().map(VendorInvite::getVendorId).collect(Collectors.toSet());
        boolean mayInvite = Caller.hasPermission(Permissions.RFQ_ENGINEER) && INVITABLE.contains(rfq.status());
        boolean mayCompare = Caller.hasPermission(Permissions.RFQ_COMPARE) && CHOOSABLE.contains(rfq.status());

        List<RfqVendorCandidate> candidates = vendors.eligibleForRfqs().stream().map(vendor -> {
            List<String> missing = required.stream().filter(code -> !vendor.skillCodes().contains(code)).toList();
            return new RfqVendorCandidate(vendor, missing.isEmpty(), missing, invitedVendors.contains(vendor.id()));
        }).sorted((a, b) -> Boolean.compare(b.matches(), a.matches())).toList();

        Map<UUID, QuoteView> quotes = quoteReader.byInvite(rows.stream().map(VendorInvite::getId).toList(), parts);
        Map<UUID, Long> downloads = downloadCounts(rfqId);
        List<RfqVendorInvite> inviteViews = rows.stream().map(invite -> {
            VendorCandidate vendor = vendors.candidate(invite.getVendorId()).orElse(null);
            return new RfqVendorInvite(invite.getId(), invite.getVendorId(),
                    vendor == null ? null : vendor.vendorNumber(), vendor == null ? "Unknown vendor"
                    : vendor.companyName(), vendor == null ? null : vendor.statusName(), invite.getStatus().name(),
                    invite.getDueAt(), invite.getInstructions(), invite.getInvitedAt(), invite.isOutdated(),
                    invite.getOutdatedNote(), invite.getRemindedAt(), invite.getDeclinedReason(),
                    invite.getClosedReason(), quotes.get(invite.getId()),
                    downloads.getOrDefault(invite.getId(), 0L));
        }).toList();

        ReleasedSet set = released.latest(rfqId).orElse(null);
        List<String> sendMissing = new ArrayList<>();
        if (INVITABLE.contains(rfq.status())) {
            addMissing(sendMissing, workflow.checkGate("rfq-parts-reviewed", rfqId));
            addMissing(sendMissing, workflow.checkGate("rfq-drawings-released", rfqId));
        } else {
            sendMissing.add("The RFQ must be in back office review");
        }
        return new RfqVendorPanel(rfqId, released.refNo(rfqId).orElse(null), rfq.status(), set != null,
                set != null && set.current(), set == null ? null : set.releaseNo(), sendMissing, mayInvite,
                mayCompare, required, parts.stream().map(QuotationService::part).toList(), candidates, inviteViews,
                selections(rfqId));
    }

    private static void addMissing(List<String> missing, GateResult result) {
        if (!result.passed()) {
            missing.addAll(result.missing().isEmpty() ? List.of(result.message()) : result.missing());
        }
    }

    private static RfqVendorPart part(VendorPart part) {
        return new RfqVendorPart(part.partId(), part.label(), part.revision(), part.description(), part.quantity(),
                part.material(), part.tolerance(), part.feasibility(), part.requiredSkills());
    }

    // ---- Invites (ST-17.2) ----------------------------------------------------------------------------

    @Transactional
    public RfqVendorPanel invite(UUID rfqId, VendorInviteInput input) {
        RfqCard rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.RFQ_ENGINEER);
        LocalDate today = LocalDate.now(INDIA);
        if (!input.dueDate().isAfter(today)) {
            throw new BusinessException("DUE_DATE_TOO_EARLY", HttpStatus.BAD_REQUEST,
                    "Give vendors at least until tomorrow to quote");
        }
        if (input.dueDate().isAfter(today.plusDays(90))) {
            throw new BusinessException("DUE_DATE_TOO_LATE", HttpStatus.BAD_REQUEST,
                    "The quote due date must be within 90 days");
        }
        Set<UUID> vendorIds = new LinkedHashSet<>(input.vendorIds());
        for (UUID vendorId : vendorIds) {
            if (!vendors.mayReceiveRfqs(vendorId)) {
                String name = vendors.candidate(vendorId).map(VendorCandidate::companyName).orElse("A vendor");
                throw new BusinessException("VENDOR_NOT_APPROVED", HttpStatus.CONFLICT, name
                        + " is not an active vendor: only Active, Pilot order and Approved active vendors get RFQs");
            }
        }
        // Hard gates FR-WF-02: parts reviewed and anonymised drawings released, checked again on every send.
        if ("IN_REVIEW".equals(rfq.status())) {
            quoting.move(rfqId, "send-to-vendors", null);
        } else if ("SENT_TO_VENDORS".equals(rfq.status())) {
            workflow.requireGate("rfq-parts-reviewed", rfqId);
            workflow.requireGate("rfq-drawings-released", rfqId);
        } else {
            throw new BusinessException("RFQ_NOT_READY_FOR_VENDORS", HttpStatus.CONFLICT,
                    "Vendors are invited once the RFQ has been reviewed");
        }
        String refNo = released.refNo(rfqId).orElseThrow();
        Instant dueAt = input.dueDate().atTime(LocalTime.of(23, 59)).atZone(INDIA).toInstant();
        String instructions = input.instructions() == null || input.instructions().isBlank() ? null
                : input.instructions().trim();
        int partCount = quoting.vendorParts(rfqId).size();
        Instant now = Instant.now();
        UUID me = Caller.requireUserId();
        for (UUID vendorId : vendorIds) {
            VendorInvite invite = invites.findByRfqIdAndVendorId(rfqId, vendorId)
                    .orElseGet(() -> new VendorInvite(rfqId, vendorId));
            boolean again = invite.getVersion() != null;
            Map<String, Object> before = again ? invite.auditView() : null;
            invite.send(dueAt, instructions, me, now);
            invites.save(invite);
            audit.record("VENDOR_INVITED", "rfq", rfqId, rfq.customerId(), before, invite.auditView());
            String due = LONG_DATE.format(input.dueDate());
            onboarding.tellVendor(vendorId, (again ? "Updated RFQ " : "New RFQ ") + refNo + ": quote by " + due,
                    (again ? "factoryHub has updated RFQ " + refNo + ". Please check the drawings and your quote."
                            : "factoryHub invites you to quote RFQ " + refNo + " (" + partCount + " part"
                            + (partCount == 1 ? "" : "s") + ").")
                            + "\n\nQuotes are due by 23:59 IST on " + due + ". Sign in to factoryHub and open "
                            + "RFQs to download the drawings and submit your quote."
                            + (instructions == null ? "" : "\n\nInstructions from factoryHub:\n" + instructions)
                            + "\n\nThe drawings are confidential and issued to you only; every download is "
                            + "watermarked and logged.");
        }
        return panel(rfqId);
    }

    // ---- Comparison and decision (ST-17.5) ------------------------------------------------------------

    @Transactional
    public RfqVendorPanel select(UUID rfqId, List<PartSelectionInput> choices) {
        RfqCard rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.RFQ_COMPARE);
        if (!CHOOSABLE.contains(rfq.status())) {
            throw new BusinessException("RFQ_NOT_WITH_VENDORS", HttpStatus.CONFLICT,
                    "Vendors are chosen while the RFQ is with vendors or being quoted");
        }
        List<VendorPart> parts = quoting.vendorParts(rfqId);
        Set<UUID> partIds = parts.stream().map(VendorPart::partId).collect(Collectors.toSet());
        Map<UUID, VendorInvite> byId = invites.findByRfqIdOrderByInvitedAt(rfqId).stream()
                .collect(Collectors.toMap(VendorInvite::getId, invite -> invite));
        Map<UUID, QuoteView> quotes = quoteReader.byInvite(byId.keySet(), parts);
        Map<UUID, RfqVendorSelection> current = selections(rfqId).stream()
                .collect(Collectors.toMap(RfqVendorSelection::partId, selection -> selection));
        Instant now = Instant.now();
        UUID me = Caller.requireUserId();
        for (PartSelectionInput choice : choices) {
            if (!partIds.contains(choice.partId())) {
                throw new BusinessException("PART_NOT_FOUND", HttpStatus.NOT_FOUND, "Part not found");
            }
            RfqVendorSelection before = current.get(choice.partId());
            if (choice.inviteId() == null) {
                if (before != null) {
                    jdbc.update("delete from quote.part_selection where part_id = ?", choice.partId());
                    audit.record("QUOTE_SELECTION_CHANGED", "rfq", rfqId, rfq.customerId(), selectionAudit(before),
                            null);
                }
                continue;
            }
            VendorInvite invite = byId.get(choice.inviteId());
            QuoteView quote = invite == null ? null : quotes.get(invite.getId());
            QuoteLineView line = quote == null ? null : quote.lines().stream()
                    .filter(candidate -> candidate.partId().equals(choice.partId())).findFirst().orElse(null);
            if (invite == null || invite.getStatus() != VendorInvite.Status.QUOTED || line == null
                    || "CANNOT_MAKE".equals(line.feasibility())) {
                throw new BusinessException("NO_QUOTE_FOR_PART", HttpStatus.CONFLICT,
                        "Choose a vendor that quoted this part");
            }
            String note = choice.note() == null || choice.note().isBlank() ? null : choice.note().trim();
            jdbc.update("""
                    insert into quote.part_selection (part_id, rfq_id, invite_id, note, selected_at, selected_by)
                    values (?, ?, ?, ?, ?, ?)
                    on conflict (part_id) do update set invite_id = excluded.invite_id, note = excluded.note,
                        selected_at = excluded.selected_at, selected_by = excluded.selected_by""",
                    choice.partId(), rfqId, invite.getId(), note, Timestamp.from(now), me);
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("partId", choice.partId());
            after.put("inviteId", invite.getId());
            after.put("vendorId", invite.getVendorId());
            after.put("note", note);
            audit.record("QUOTE_SELECTION_CHANGED", "rfq", rfqId, rfq.customerId(),
                    before == null ? null : selectionAudit(before), after);
        }
        return panel(rfqId);
    }

    /** Not quoting the RFQ (FR-OR-07): the RFQ closes as Not quoted, the client and the vendors are told. */
    @Transactional
    public RfqVendorPanel noQuote(UUID rfqId, String reason) {
        RfqCard rfq = staffRfq(rfqId);
        quoting.move(rfqId, "no-quote", reason.trim());
        String refNo = released.refNo(rfqId).orElse(null);
        for (VendorInvite invite : invites.findByRfqIdOrderByInvitedAt(rfqId)) {
            if (!invite.open()) {
                continue;
            }
            Map<String, Object> before = invite.auditView();
            invite.close("factoryHub is not quoting this RFQ");
            invites.save(invite);
            audit.record("VENDOR_INVITE_CLOSED", "rfq", rfqId, rfq.customerId(), before, invite.auditView());
            if (refNo != null) {
                onboarding.tellVendor(invite.getVendorId(), "RFQ " + refNo + " closed", "factoryHub has closed RFQ "
                        + refNo + " without placing an order. Thank you for your time; no further action is "
                        + "needed.");
            }
        }
        return panel(rfqId);
    }

    // ---- Helpers --------------------------------------------------------------------------------------

    /** The RFQ, for staff with rfq:view (RfqDrawings checks it); never for customers or vendors. */
    private RfqCard staffRfq(UUID rfqId) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        return rfqs.rfq(rfqId);
    }

    private List<RfqVendorSelection> selections(UUID rfqId) {
        return jdbc.query("""
                        select part_id, invite_id, note, selected_at, selected_by from quote.part_selection
                        where rfq_id = ?""",
                (row, index) -> new RfqVendorSelection(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getString(3), row.getTimestamp(4).toInstant(),
                        name(row.getObject(5, UUID.class))), rfqId);
    }

    private Map<UUID, Long> downloadCounts(UUID rfqId) {
        Map<UUID, Long> counts = new HashMap<>();
        jdbc.query("""
                select d.invite_id, count(*) from quote.vendor_download d
                join quote.vendor_invite i on i.id = d.invite_id where i.rfq_id = ? group by d.invite_id""",
                row -> {
                    counts.put(row.getObject(1, UUID.class), row.getLong(2));
                }, rfqId);
        return counts;
    }

    private static Map<String, Object> selectionAudit(RfqVendorSelection selection) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("partId", selection.partId());
        view.put("inviteId", selection.inviteId());
        view.put("note", selection.note());
        return view;
    }

    private String name(UUID userId) {
        return userId == null ? null : users.find(userId).map(UserDirectory.Contact::displayName).orElse(null);
    }
}
