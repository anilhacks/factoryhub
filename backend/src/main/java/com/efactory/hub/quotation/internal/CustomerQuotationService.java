package com.efactory.hub.quotation.internal;

import com.efactory.hub.anonymisation.ReleasedDrawings;
import com.efactory.hub.customer.CustomerDirectory;
import com.efactory.hub.customer.CustomerDirectory.CustomerCard;
import com.efactory.hub.documents.DocumentTemplates;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.GeneratedDocument;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.LostReasonChoice;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.LostReasonInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.LostReasonView;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.LostView;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.MarkLostInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationLineInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationLineView;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationPanel;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationSettingsInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationSettingsView;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationSummary;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationView;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuoteActivityInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuoteActivityView;
import com.efactory.hub.quotation.internal.QuotationViews.QuoteLineView;
import com.efactory.hub.quotation.internal.QuotationViews.QuoteView;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqDrawings;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.ClientPart;
import com.efactory.hub.rfq.RfqQuoting.QuotingRfq;
import com.efactory.hub.rfq.RfqQuoting.VendorPart;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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
import java.util.stream.Stream;

/**
 * Customer quotations, staff side (EP-18): the costing sheet built from the chosen vendors' quotes (ST-18.1),
 * approval when a margin is low (D-53), the Quotation Number and PDF sent to the client (ST-18.2), follow-up
 * (ST-18.4), revisions and lost reasons (ST-18.5). Every change is audit-logged; nothing that names a vendor or
 * its cost goes to the client (FR-CF-02).
 */
@Service
class CustomerQuotationService {

    static final String TEMPLATE = "CUSTOMER_QUOTATION";
    /** The RFQ's workflow (workflows.yml), for tasks on the RFQ. */
    static final String ENQUIRY_WORKFLOW = "enquiry";
    static final Set<String> QUOTABLE = Set.of("SENT_TO_VENDORS", "QUOTED", "FOLLOW_UP");
    static final Set<String> FOLLOWING_UP = Set.of("QUOTED", "FOLLOW_UP");
    static final String FOLLOW_UP_TASK = "follow-up-quote";
    static final String APPROVE_TASK = "approve-quotation";
    static final String REVISE_TASK = "revise-quotation";
    static final String PO_TASK = "collect-po";
    private static final Set<String> ACTIVITY_KINDS = Set.of("CALL", "EMAIL", "MEETING", "NOTE");
    private static final int MAX_VALIDITY_DAYS = 180;

    private final QuotationRepository quotations;
    private final QuotationLineRepository lines;
    private final LostReasonRepository lostReasons;
    private final VendorInviteRepository invites;
    private final QuoteReader quoteReader;
    private final QuoteSettings settings;
    private final RfqDrawings rfqCards;
    private final RfqQuoting quoting;
    private final CustomerDirectory customers;
    private final VendorDirectory vendors;
    private final VendorOnboarding onboarding;
    private final ReleasedDrawings released;
    private final DocumentTemplates templates;
    private final BusinessNumbers numbers;
    private final WorkflowEngine workflow;
    private final UserDirectory users;
    private final AuditTrail audit;
    private final JdbcTemplate jdbc;
    private final QuotationProperties properties;
    private final NotificationSender notifications;

    CustomerQuotationService(QuotationRepository quotations, QuotationLineRepository lines,
            LostReasonRepository lostReasons, VendorInviteRepository invites, QuoteReader quoteReader,
            QuoteSettings settings, RfqDrawings rfqCards, RfqQuoting quoting, CustomerDirectory customers,
            VendorDirectory vendors, VendorOnboarding onboarding, ReleasedDrawings released,
            DocumentTemplates templates, BusinessNumbers numbers, WorkflowEngine workflow, UserDirectory users,
            AuditTrail audit, JdbcTemplate jdbc, QuotationProperties properties, NotificationSender notifications) {
        this.quotations = quotations;
        this.lines = lines;
        this.lostReasons = lostReasons;
        this.invites = invites;
        this.quoteReader = quoteReader;
        this.settings = settings;
        this.rfqCards = rfqCards;
        this.quoting = quoting;
        this.customers = customers;
        this.vendors = vendors;
        this.onboarding = onboarding;
        this.released = released;
        this.templates = templates;
        this.numbers = numbers;
        this.workflow = workflow;
        this.users = users;
        this.audit = audit;
        this.jdbc = jdbc;
        this.properties = properties;
        this.notifications = notifications;
    }

    // ---- Panel --------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public QuotationPanel panel(UUID rfqId) {
        QuotingRfq rfq = staffRfq(rfqId);
        QuoteSettings.Values values = settings.read();
        boolean mayPrepare = Caller.hasPermission(Permissions.QUOTE_PREPARE);
        boolean mayApprove = Caller.hasPermission(Permissions.QUOTE_APPROVE);
        List<Quotation> versions = quotations.findByRfqIdOrderByRevisionDescCreatedAtDesc(rfqId);
        Map<UUID, List<QuotationLine>> linesByQuotation = lines.findByQuotationIdInOrderByPosition(
                versions.stream().map(Quotation::getId).toList()).stream()
                .collect(Collectors.groupingBy(QuotationLine::getQuotationId, LinkedHashMap::new, Collectors.toList()));
        Map<UUID, VendorInvite> inviteById = invites.findByRfqIdOrderByInvitedAt(rfqId).stream()
                .collect(Collectors.toMap(VendorInvite::getId, Function.identity()));
        LocalDate today = LocalDate.now(QuotationService.INDIA);
        List<QuotationView> views = versions.stream().map(quotation -> view(quotation,
                linesByQuotation.getOrDefault(quotation.getId(), List.of()), inviteById, today, mayPrepare,
                mayApprove)).toList();

        Selection selection = selection(rfqId);
        List<String> startMissing = new ArrayList<>();
        if (!mayPrepare) {
            startMissing.add("You need the quote:prepare permission");
        }
        startMissing.addAll(startBlockers(rfq, versions, selection));
        boolean following = FOLLOWING_UP.contains(rfq.status());
        LostView lost = lost(rfqId);
        return new QuotationPanel(rfqId, rfq.status(), mayPrepare, mayApprove, startMissing.isEmpty(), startMissing,
                selection.unquoted(), mayPrepare && following, mayPrepare && QUOTABLE.contains(rfq.status()),
                values.defaultMarginPercent(), values.approvalBelowMarginPercent(), views, activities(rfqId, versions),
                lostReasons.findAllByOrderBySortOrderAscNameAsc().stream().filter(LostReason::isActive)
                        .map(reason -> new LostReasonChoice(reason.getCode(), reason.getName())).toList(),
                lost);
    }

    // ---- List (back office) -------------------------------------------------------------------------------

    /**
     * The latest quotation of each enquiry, most recently changed first, optionally by status of that version
     * (or EXPIRED) and by a search over the number, Lead No., title and client.
     */
    @Transactional(readOnly = true)
    public List<QuotationSummary> list(String status, String q) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.RFQ_VIEW);
        LocalDate today = LocalDate.now(QuotationService.INDIA);
        Map<UUID, List<Quotation>> byRfq = quotations.findAllByOrderByRfqIdAscRevisionDescCreatedAtDesc().stream()
                .collect(Collectors.groupingBy(Quotation::getRfqId, LinkedHashMap::new, Collectors.toList()));
        String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase(Locale.ROOT);
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        List<QuotationSummary> rows = new ArrayList<>();
        for (List<Quotation> versions : byRfq.values()) {
            Quotation latest = versions.getFirst();
            boolean expired = latest.getStatus() == Quotation.Status.SENT && latest.expired(today);
            if (wanted != null && !(wanted.equals("EXPIRED") ? expired : wanted.equals(latest.getStatus().name()))) {
                continue;
            }
            QuotingRfq rfq = quoting.rfq(latest.getRfqId());
            String number = latest.displayNumber();
            if (needle != null && Stream.of(number, rfq.number(), rfq.title(), rfq.companyName())
                    .noneMatch(text -> text != null && text.toLowerCase(Locale.ROOT).contains(needle))) {
                continue;
            }
            BigDecimal margin = latest.getPartsTotal().signum() == 0 ? BigDecimal.ZERO
                    : latest.getPartsTotal().subtract(latest.getCostTotal()).multiply(BigDecimal.valueOf(100))
                            .divide(latest.getPartsTotal(), 2, RoundingMode.HALF_UP);
            rows.add(new QuotationSummary(latest.getId(), latest.getRfqId(), number, latest.getRevision(),
                    latest.getStatus().name(), expired ? "Expired" : statusName(latest.getStatus()), expired,
                    rfq.number(), rfq.title(), rfq.status(), rfq.companyName(), latest.getTotal(), margin,
                    latest.getValidUntil(), latest.getSentAt(), latest.getUpdatedAt(), versions.size()));
        }
        rows.sort(Comparator.comparing(QuotationSummary::updatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return rows;
    }

    private List<String> startBlockers(QuotingRfq rfq, List<Quotation> versions, Selection selection) {
        List<String> missing = new ArrayList<>();
        if (!QUOTABLE.contains(rfq.status())) {
            missing.add("The RFQ must be with vendors or already quoted");
        }
        if (rfq.customerId() == null) {
            missing.add("The enquiry must be linked to a customer");
        }
        if (versions.stream().anyMatch(version -> Quotation.Status.OPEN.contains(version.getStatus()))) {
            missing.add("A quotation is already being prepared");
        }
        if (versions.stream().anyMatch(version -> version.getStatus() == Quotation.Status.ACCEPTED)) {
            missing.add("The client has accepted a quotation; the order comes next");
        }
        if (selection.choices().isEmpty()) {
            missing.add("Choose a vendor for at least one part in the Vendors panel");
        }
        return missing;
    }

    // ---- Start a version (ST-18.1, ST-18.5) ---------------------------------------------------------------

    @Transactional
    public QuotationPanel start(UUID rfqId) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_PREPARE);
        List<Quotation> versions = quotations.findByRfqIdOrderByRevisionDescCreatedAtDesc(rfqId);
        Selection selection = selection(rfqId);
        List<String> blockers = startBlockers(rfq, versions, selection);
        if (!blockers.isEmpty()) {
            throw new BusinessException("QUOTATION_CANNOT_START", HttpStatus.CONFLICT, blockers.getFirst(),
                    Map.of("missing", blockers));
        }
        QuoteSettings.Values values = settings.read();
        Quotation previous = versions.stream().filter(version -> version.getNumber() != null).findFirst()
                .orElse(null);
        int revision = previous == null ? 0 : previous.getRevision() + 1;
        LocalDate validUntil = LocalDate.now(QuotationService.INDIA).plusDays(values.validityDays());
        Quotation quotation = new Quotation(rfqId, rfq.customerId(), revision, validUntil,
                previous == null ? values.paymentTerms() : previous.getPaymentTerms(),
                previous == null ? values.deliveryTerms() : previous.getDeliveryTerms(), values.gstPercent(),
                values.approvalBelowMarginPercent());
        if (previous != null) {
            quotation.edit(validUntil, previous.getPaymentTerms(), previous.getDeliveryTerms(), previous.getNotes(),
                    previous.getLogisticsCharge());
        }
        quotations.saveAndFlush(quotation);

        Map<UUID, QuotationLine> before = previous == null ? Map.of()
                : lines.findByQuotationIdOrderByPosition(previous.getId()).stream()
                        .collect(Collectors.toMap(QuotationLine::getPartId, Function.identity()));
        Map<UUID, ClientPart> clientParts = quoting.clientParts(rfqId).stream()
                .collect(Collectors.toMap(ClientPart::partId, Function.identity()));
        List<QuotationLine> created = new ArrayList<>();
        int position = 0;
        for (Choice choice : selection.choices()) {
            QuotationLine earlier = before.get(choice.part().partId());
            QuotationLine line;
            if (earlier != null && earlier.getInviteId().equals(choice.inviteId())
                    && earlier.getPartRevision() == choice.part().revision()
                    && earlier.getVendorUnitCost().compareTo(choice.unitPrice()) == 0) {
                line = earlier.copyFor(quotation.getId());
            } else {
                ClientPart client = clientParts.get(choice.part().partId());
                line = new QuotationLine(quotation.getId(), position, choice.part().partId(), choice.part().label(),
                        choice.part().revision(), description(client, choice.part()),
                        choice.part().quantity() == null ? 1 : choice.part().quantity(), choice.inviteId(),
                        choice.unitPrice(), choice.leadTimeDays(), values.defaultMarginPercent(),
                        values.gstPercent(), choice.leadTimeDays());
                if (earlier != null) {
                    line.edit(earlier.getDescription(), earlier.getMaterialPerUnit(),
                            earlier.getInspectionPerUnit(), earlier.getMarginPercent(), earlier.getGstPercent(),
                            Math.max(earlier.getLeadTimeDays(), choice.leadTimeDays()));
                }
            }
            created.add(line);
            position++;
        }
        lines.saveAll(created);
        recalculate(quotation, created);
        quotations.save(quotation);
        audit.record("QUOTATION_STARTED", "quotation", quotation.getId(), rfq.customerId(), null,
                auditView(quotation, created));
        return panel(rfqId);
    }

    private static String description(ClientPart client, VendorPart part) {
        if (client == null) {
            return part.label();
        }
        StringBuilder text = new StringBuilder(client.name());
        if (client.customerPartNumber() != null && !client.customerPartNumber().isBlank()) {
            text.append(" (your part no. ").append(client.customerPartNumber()).append(')');
        }
        if (client.material() != null && !client.material().isBlank()) {
            text.append(", ").append(client.material());
        }
        return text.toString();
    }

    // ---- Edit (ST-18.1) -----------------------------------------------------------------------------------

    @Transactional
    public QuotationPanel edit(UUID rfqId, UUID quotationId, QuotationInput input) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_PREPARE);
        Quotation quotation = quotation(rfqId, quotationId);
        requireDraft(quotation);
        LocalDate today = LocalDate.now(QuotationService.INDIA);
        if (!input.validUntil().isAfter(today) || input.validUntil().isAfter(today.plusDays(MAX_VALIDITY_DAYS))) {
            throw new BusinessException("VALIDITY_INVALID", HttpStatus.BAD_REQUEST,
                    "A quotation must be valid after today and for at most " + MAX_VALIDITY_DAYS + " days");
        }
        List<QuotationLine> current = lines.findByQuotationIdOrderByPosition(quotationId);
        Map<String, Object> before = auditView(quotation, current);
        Map<UUID, QuotationLineInput> byId = input.lines().stream()
                .collect(Collectors.toMap(QuotationLineInput::lineId, Function.identity(), (a, b) -> a));
        if (byId.size() != current.size() || !current.stream().map(QuotationLine::getId).allMatch(byId::containsKey)) {
            throw new BusinessException("QUOTATION_LINES_MISMATCH", HttpStatus.BAD_REQUEST,
                    "Send every line of the quotation once");
        }
        for (QuotationLine line : current) {
            QuotationLineInput change = byId.get(line.getId());
            line.edit(change.description().trim(), change.materialPerUnit(), change.inspectionPerUnit(),
                    change.marginPercent(), change.gstPercent(), change.leadTimeDays());
        }
        quotation.edit(input.validUntil(), clean(input.paymentTerms()), clean(input.deliveryTerms()),
                clean(input.notes()), input.logisticsCharge());
        lines.saveAll(current);
        recalculate(quotation, current);
        quotations.save(quotation);
        audit.record("QUOTATION_CHANGED", "quotation", quotation.getId(), rfq.customerId(), before,
                auditView(quotation, current));
        return panel(rfqId);
    }

    @Transactional
    public QuotationPanel discard(UUID rfqId, UUID quotationId) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_PREPARE);
        Quotation quotation = quotation(rfqId, quotationId);
        requireDraft(quotation);
        List<QuotationLine> current = lines.findByQuotationIdOrderByPosition(quotationId);
        Map<String, Object> before = auditView(quotation, current);
        lines.deleteByQuotationId(quotationId);
        quotations.delete(quotation);
        audit.record("QUOTATION_DISCARDED", "quotation", quotationId, rfq.customerId(), before, null);
        return panel(rfqId);
    }

    // ---- Send and approve (ST-18.1, ST-18.2, D-53) --------------------------------------------------------

    /** Sends the draft to the client, or to an approver first when a margin is below the threshold. */
    @Transactional
    public QuotationPanel send(UUID rfqId, UUID quotationId) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_PREPARE);
        Quotation quotation = quotation(rfqId, quotationId);
        requireDraft(quotation);
        List<QuotationLine> current = lines.findByQuotationIdOrderByPosition(quotationId);
        requireSendable(rfq, quotation, current);
        recalculate(quotation, current);
        if (quotation.needsApproval()) {
            Map<String, Object> before = auditView(quotation, current);
            quotation.requestApproval(Instant.now(), Caller.requireUserId());
            quotations.save(quotation);
            audit.record("QUOTATION_APPROVAL_REQUESTED", "quotation", quotation.getId(), rfq.customerId(), before,
                    auditView(quotation, current));
            workflow.openTask(ENQUIRY_WORKFLOW, ref(rfq), APPROVE_TASK, "Approve the quotation: margin below "
                    + percent(quotation.getApprovalThreshold()) + "%", Permissions.QUOTE_APPROVE, Duration.ofDays(1),
                    List.of("FACTORY_HUB_SUPER_ADMIN"));
            String body = "A quotation for " + rfq.number() + " (\"" + rfq.title() + "\", " + rfq.companyName()
                    + ") has a margin of " + percent(quotation.getLowestMarginPercent()) + "% on at least one part, "
                    + "below the " + percent(quotation.getApprovalThreshold()) + "% threshold. Total INR "
                    + money(quotation.getTotal()) + ". Please approve it or return it in the back office.";
            users.activeStaffWithPermission(Permissions.QUOTE_APPROVE).stream()
                    .filter(person -> !person.userId().equals(Caller.requireUserId()))
                    .forEach(person -> email(person.email(), "Quotation to approve: " + rfq.number(), body));
            return panel(rfqId);
        }
        deliver(rfq, quotation, current);
        return panel(rfqId);
    }

    @Transactional
    public QuotationPanel approve(UUID rfqId, UUID quotationId, String note) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_APPROVE);
        Quotation quotation = quotation(rfqId, quotationId);
        requireAwaitingApproval(quotation);
        if (Caller.requireUserId().equals(quotation.getApprovalRequestedBy())) {
            throw new BusinessException("APPROVER_IS_PREPARER", HttpStatus.CONFLICT,
                    "Another person must approve a quotation you sent for approval");
        }
        List<QuotationLine> current = lines.findByQuotationIdOrderByPosition(quotationId);
        requireSendable(rfq, quotation, current);
        Map<String, Object> before = auditView(quotation, current);
        quotation.approve(Instant.now(), Caller.requireUserId(), clean(note));
        audit.record("QUOTATION_APPROVED", "quotation", quotation.getId(), rfq.customerId(), before,
                auditView(quotation, current));
        workflow.closeTasks(rfqId, APPROVE_TASK, "Approved");
        deliver(rfq, quotation, current);
        return panel(rfqId);
    }

    @Transactional
    public QuotationPanel returnForChanges(UUID rfqId, UUID quotationId, String note) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_APPROVE);
        Quotation quotation = quotation(rfqId, quotationId);
        requireAwaitingApproval(quotation);
        String text = clean(note);
        if (text == null) {
            throw new BusinessException("NOTE_REQUIRED", HttpStatus.BAD_REQUEST, "Say what must change");
        }
        List<QuotationLine> current = lines.findByQuotationIdOrderByPosition(quotationId);
        Map<String, Object> before = auditView(quotation, current);
        UUID requester = quotation.getApprovalRequestedBy();
        quotation.returnToDraft(text);
        quotations.save(quotation);
        audit.record("QUOTATION_RETURNED", "quotation", quotation.getId(), rfq.customerId(), before,
                auditView(quotation, current));
        workflow.closeTasks(rfqId, APPROVE_TASK, "Returned for changes");
        if (requester != null) {
            users.find(requester).ifPresent(person -> email(person.email(), "Quotation returned: " + rfq.number(),
                    "The quotation for " + rfq.number() + " (\"" + rfq.title() + "\") was returned for changes:\n\n"
                            + text));
        }
        return panel(rfqId);
    }

    private void requireSendable(QuotingRfq rfq, Quotation quotation, List<QuotationLine> current) {
        if (!QUOTABLE.contains(quoting.status(rfq.id()))) {
            throw new BusinessException("RFQ_NOT_QUOTABLE", HttpStatus.CONFLICT,
                    "The RFQ must be with vendors or already quoted");
        }
        if (current.isEmpty()) {
            throw new BusinessException("QUOTATION_EMPTY", HttpStatus.CONFLICT, "The quotation has no parts");
        }
        if (!quotation.getValidUntil().isAfter(LocalDate.now(QuotationService.INDIA))) {
            throw new BusinessException("VALIDITY_INVALID", HttpStatus.CONFLICT,
                    "Set a validity date after today before sending");
        }
        if (current.stream().anyMatch(line -> line.getUnitPrice().signum() <= 0)) {
            throw new BusinessException("PRICE_INVALID", HttpStatus.CONFLICT, "Every part needs a price above zero");
        }
    }

    /** Numbers the version, makes its PDF, sends it to the client and supersedes the one before. */
    private void deliver(QuotingRfq rfq, Quotation quotation, List<QuotationLine> current) {
        Map<String, Object> before = auditView(quotation, current);
        String number = quotations.findByRfqIdOrderByRevisionDescCreatedAtDesc(rfq.id()).stream()
                .map(Quotation::getNumber).filter(Objects::nonNull).findFirst()
                .orElseGet(() -> numbers.next(NumberType.QUOTATION));
        String display = number + "-R" + quotation.getRevision();
        Instant now = Instant.now();
        CustomerCard customer = customers.find(quotation.getCustomerId()).orElse(null);
        GeneratedDocument pdf = templates.generate(TEMPLATE, pdfFields(rfq, customer, quotation, current, display, now),
                FilePurpose.CUSTOMER_QUOTATION, quotation.getCustomerId(), display + ".pdf");
        for (Quotation older : quotations.findByRfqIdAndStatusIn(rfq.id(), List.of(Quotation.Status.SENT,
                Quotation.Status.REJECTED, Quotation.Status.REVISION_REQUESTED))) {
            Map<String, Object> olderBefore = older.auditView();
            older.moveTo(Quotation.Status.SUPERSEDED);
            quotations.save(older);
            audit.record("QUOTATION_SUPERSEDED", "quotation", older.getId(), rfq.customerId(), olderBefore,
                    older.auditView());
        }
        quotation.send(number, now, Caller.requireUserId(), pdf.file().id(), pdf.templateVersion());
        quotations.save(quotation);
        audit.record("QUOTATION_SENT", "quotation", quotation.getId(), rfq.customerId(), before,
                auditView(quotation, current));
        quoting.moveAsSystem(rfq.id(), "send-quote", "Quotation " + display + " sent");
        workflow.closeTasks(rfq.id(), REVISE_TASK, "Revision sent");
        quoting.tellClient(rfq.id(), "Quotation " + display + " for your enquiry " + rfq.number(),
                "Thank you for your enquiry " + rfq.number() + " (\"" + rfq.title() + "\"). Our quotation " + display
                        + " is ready: INR " + money(quotation.getTotal()) + " including GST, valid until "
                        + QuotationService.LONG_DATE.format(quotation.getValidUntil()) + ".\n\nSign in to "
                        + "factoryHub and open RFQs & quotes to read it, download the PDF, accept it or ask for a "
                        + "revision.");
    }

    private Map<String, String> pdfFields(QuotingRfq rfq, CustomerCard customer, Quotation quotation,
            List<QuotationLine> current, String display, Instant now) {
        Contact sales = Optional.ofNullable(rfq.salesOwnerId()).flatMap(users::find)
                .or(() -> Caller.userId().flatMap(users::find)).orElse(null);
        Map<String, String> fields = new HashMap<>();
        fields.put("quotation.number", display);
        fields.put("quotation.date", QuotationService.LONG_DATE.format(now.atZone(QuotationService.INDIA)));
        fields.put("quotation.validUntil", QuotationService.LONG_DATE.format(quotation.getValidUntil()));
        fields.put("quotation.lines", current.stream().map(line -> "- " + line.getPartLabel() + " "
                + line.getDescription() + ": " + line.getQuantity() + " pcs at INR " + money(line.getUnitPrice())
                + " = INR " + money(line.amount()) + "; GST " + percent(line.getGstPercent()) + "%; lead time "
                + line.getLeadTimeDays() + " days").collect(Collectors.joining("\n")));
        fields.put("quotation.partsTotal", money(quotation.getPartsTotal()));
        fields.put("quotation.logistics", money(quotation.getLogisticsCharge()));
        fields.put("quotation.subtotal", money(quotation.getSubtotal()));
        fields.put("quotation.gst", money(quotation.getGstAmount()));
        fields.put("quotation.total", money(quotation.getTotal()));
        fields.put("quotation.paymentTerms", quotation.getPaymentTerms());
        fields.put("quotation.deliveryTerms", quotation.getDeliveryTerms());
        fields.put("quotation.notes", quotation.getNotes() == null ? "None." : quotation.getNotes());
        fields.put("customer.legalName", customer == null ? rfq.companyName() : customer.companyName());
        fields.put("customer.customerNumber", customer == null ? null : customer.customerNumber());
        fields.put("customer.gstin", customer == null ? null : customer.gstin());
        fields.put("contact.name", rfq.contactName() != null ? rfq.contactName()
                : customer == null ? null : customer.contactName());
        fields.put("rfq.leadNumber", rfq.number());
        fields.put("rfq.title", rfq.title());
        fields.put("sales.name", sales == null ? "factoryHub Sales" : sales.displayName());
        fields.put("sales.email", sales == null ? null : sales.email());
        return fields;
    }

    // ---- Follow-up (ST-18.4) ------------------------------------------------------------------------------

    @Transactional
    public QuotationPanel logActivity(UUID rfqId, QuoteActivityInput input) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_PREPARE);
        if (!FOLLOWING_UP.contains(rfq.status())) {
            throw new BusinessException("RFQ_NOT_QUOTED", HttpStatus.CONFLICT,
                    "Follow-ups are logged once a quotation is with the client");
        }
        String kind = input.kind().trim().toUpperCase(Locale.ROOT);
        if (!ACTIVITY_KINDS.contains(kind)) {
            throw new BusinessException("ACTIVITY_KIND_UNKNOWN", HttpStatus.BAD_REQUEST,
                    "Kind must be CALL, EMAIL, MEETING or NOTE");
        }
        Instant now = Instant.now();
        Instant occurredAt = input.occurredAt() == null ? now : input.occurredAt();
        if (occurredAt.isAfter(now.plus(Duration.ofMinutes(5)))) {
            throw new BusinessException("ACTIVITY_IN_FUTURE", HttpStatus.BAD_REQUEST,
                    "A follow-up is logged after it happens");
        }
        UUID quotationId = quotations.findByRfqIdOrderByRevisionDescCreatedAtDesc(rfqId).stream()
                .filter(version -> version.getNumber() != null).map(Quotation::getId).findFirst().orElse(null);
        UUID id = Ids.newId();
        String note = input.note().trim();
        jdbc.update("""
                        insert into quote.activity (id, rfq_id, quotation_id, kind, note, occurred_at, recorded_at,
                        recorded_by) values (?, ?, ?, ?, ?, ?, ?, ?)""",
                id, rfqId, quotationId, kind, note, Timestamp.from(occurredAt), Timestamp.from(now),
                Caller.requireUserId());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("kind", kind);
        after.put("note", note);
        after.put("occurredAt", occurredAt);
        audit.record("QUOTE_ACTIVITY_LOGGED", "rfq", rfqId, rfq.customerId(), null, after);
        if ("QUOTED".equals(rfq.status())) {
            quoting.moveAsSystem(rfqId, "followed-up", "Follow-up: " + kind.toLowerCase(Locale.ROOT));
        } else {
            workflow.closeTasks(rfqId, FOLLOW_UP_TASK, "Followed up");
            workflow.openTask(ENQUIRY_WORKFLOW, ref(rfq), FOLLOW_UP_TASK, "Follow up the quotation with the client",
                    Permissions.QUOTE_PREPARE, properties.followUpEvery(), List.of("FACTORY_HUB_ADMIN"));
        }
        return panel(rfqId);
    }

    private List<QuoteActivityView> activities(UUID rfqId, List<Quotation> versions) {
        Map<UUID, String> numberById = versions.stream().filter(version -> version.getNumber() != null)
                .collect(Collectors.toMap(Quotation::getId, Quotation::displayNumber));
        return jdbc.query("""
                        select id, kind, note, occurred_at, recorded_at, recorded_by, quotation_id from quote.activity
                        where rfq_id = ? order by occurred_at desc""",
                (row, index) -> new QuoteActivityView(row.getObject(1, UUID.class), row.getString(2),
                        row.getString(3), row.getTimestamp(4).toInstant(), row.getTimestamp(5).toInstant(),
                        name(row.getObject(6, UUID.class)), numberById.get(row.getObject(7, UUID.class))), rfqId);
    }

    // ---- Lost (ST-18.5) -----------------------------------------------------------------------------------

    @Transactional
    public QuotationPanel markLost(UUID rfqId, MarkLostInput input) {
        QuotingRfq rfq = staffRfq(rfqId);
        Caller.requirePermission(Permissions.QUOTE_PREPARE);
        LostReason reason = lostReasons.findByCode(input.reasonCode().trim()).filter(LostReason::isActive)
                .orElseThrow(() -> new BusinessException("LOST_REASON_UNKNOWN", HttpStatus.BAD_REQUEST,
                        "Choose a reason from the list"));
        String note = clean(input.note());
        quoting.move(rfqId, "mark-lost", reason.getName() + (note == null ? "" : ": " + note));
        for (Quotation version : quotations.findByRfqIdAndStatusIn(rfqId, List.of(Quotation.Status.DRAFT,
                Quotation.Status.AWAITING_APPROVAL, Quotation.Status.SENT, Quotation.Status.ACCEPTED,
                Quotation.Status.REJECTED, Quotation.Status.REVISION_REQUESTED))) {
            Map<String, Object> before = version.auditView();
            version.moveTo(Quotation.Status.CLOSED);
            quotations.save(version);
            audit.record("QUOTATION_CLOSED", "quotation", version.getId(), rfq.customerId(), before,
                    version.auditView());
        }
        String refNo = released.refNo(rfqId).orElse(null);
        for (VendorInvite invite : invites.findByRfqIdOrderByInvitedAt(rfqId)) {
            if (!invite.open()) {
                continue;
            }
            Map<String, Object> before = invite.auditView();
            invite.close("The enquiry was closed");
            invites.save(invite);
            audit.record("VENDOR_INVITE_CLOSED", "rfq", rfqId, rfq.customerId(), before, invite.auditView());
            if (refNo != null) {
                onboarding.tellVendor(invite.getVendorId(), "RFQ " + refNo + " closed", "factoryHub has closed RFQ "
                        + refNo + " without placing an order. Thank you for your quote; no further action is needed.");
            }
        }
        Instant now = Instant.now();
        jdbc.update("""
                        insert into quote.lost_enquiry (rfq_id, reason_code, reason_name, note, recorded_at, recorded_by)
                        values (?, ?, ?, ?, ?, ?)
                        on conflict (rfq_id) do update set reason_code = excluded.reason_code,
                        reason_name = excluded.reason_name, note = excluded.note, recorded_at = excluded.recorded_at,
                        recorded_by = excluded.recorded_by""",
                rfqId, reason.getCode(), reason.getName(), note, Timestamp.from(now), Caller.requireUserId());
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("reason", reason.getCode());
        after.put("note", note);
        audit.record("ENQUIRY_LOST", "rfq", rfqId, rfq.customerId(), null, after);
        for (String task : List.of(APPROVE_TASK, REVISE_TASK, PO_TASK, FOLLOW_UP_TASK)) {
            workflow.closeTasks(rfqId, task, "Enquiry lost");
        }
        return panel(rfqId);
    }

    private LostView lost(UUID rfqId) {
        return jdbc.query("""
                        select reason_code, reason_name, note, recorded_at, recorded_by from quote.lost_enquiry
                        where rfq_id = ?""",
                (row, index) -> new LostView(row.getString(1), row.getString(2), row.getString(3),
                        row.getTimestamp(4).toInstant(), name(row.getObject(5, UUID.class))), rfqId)
                .stream().findFirst().orElse(null);
    }

    // ---- Settings (D-53 to D-56) --------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public QuotationSettingsView settingsView() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        return settingsView(settings.read());
    }

    @Transactional
    public QuotationSettingsView saveSettings(QuotationSettingsInput input) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        if (input.approvalBelowMarginPercent().compareTo(input.defaultMarginPercent()) > 0) {
            throw new BusinessException("THRESHOLD_ABOVE_DEFAULT", HttpStatus.BAD_REQUEST,
                    "The approval threshold cannot be above the default margin, or every quotation would need "
                            + "approval");
        }
        QuoteSettings.Values before = settings.read();
        QuoteSettings.Values after = new QuoteSettings.Values(input.defaultMarginPercent(),
                input.approvalBelowMarginPercent(), input.validityDays(), input.gstPercent(),
                input.expiryReminderDays(), input.paymentTerms().trim(), input.deliveryTerms().trim());
        settings.write(after);
        audit.record("QUOTATION_SETTINGS_CHANGED", "quote_setting", "QUOTATION", null, before.auditView(),
                after.auditView());
        return settingsView(after);
    }

    private static QuotationSettingsView settingsView(QuoteSettings.Values values) {
        return new QuotationSettingsView(values.defaultMarginPercent(), values.approvalBelowMarginPercent(),
                values.validityDays(), values.gstPercent(), values.expiryReminderDays(), values.paymentTerms(),
                values.deliveryTerms(), Caller.hasPermission(Permissions.MASTERS_MANAGE));
    }

    @Transactional(readOnly = true)
    public List<LostReasonView> lostReasonList() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        return lostReasons.findAllByOrderBySortOrderAscNameAsc().stream().map(CustomerQuotationService::view)
                .toList();
    }

    @Transactional
    public LostReasonView createLostReason(LostReasonInput input) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        String code = input.name().trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_|_$", "");
        if (code.isEmpty()) {
            throw new BusinessException("FIELD_REQUIRED", HttpStatus.BAD_REQUEST, "Name is required");
        }
        if (lostReasons.findByCode(code).isPresent()) {
            throw new BusinessException("MASTER_EXISTS", HttpStatus.CONFLICT, "An entry with this name exists");
        }
        LostReason reason = lostReasons.save(new LostReason(code, input.name().trim(), input.sortOrder()));
        audit.record("LOST_REASON_CREATED", "lost_reason", reason.getId(), null, null, reason.auditView());
        return view(reason);
    }

    @Transactional
    public LostReasonView updateLostReason(UUID id, LostReasonInput input) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.MASTERS_MANAGE);
        LostReason reason = lostReasons.findById(id).orElseThrow(() -> new BusinessException("NOT_FOUND",
                HttpStatus.NOT_FOUND, "No such entry"));
        Map<String, Object> before = reason.auditView();
        reason.update(input.name().trim(), input.active(), input.sortOrder());
        lostReasons.save(reason);
        audit.record("LOST_REASON_CHANGED", "lost_reason", reason.getId(), null, before, reason.auditView());
        return view(reason);
    }

    private static LostReasonView view(LostReason reason) {
        return new LostReasonView(reason.getId(), reason.getCode(), reason.getName(), reason.isActive(),
                reason.getSortOrder());
    }

    // ---- Helpers ------------------------------------------------------------------------------------------

    /** The chosen vendor per part, with its quoted price, for parts vendors still quote on. */
    private record Choice(VendorPart part, UUID inviteId, BigDecimal unitPrice, int leadTimeDays) {
    }

    private record Selection(List<Choice> choices, List<String> unquoted) {
    }

    private Selection selection(UUID rfqId) {
        List<VendorPart> parts = quoting.vendorParts(rfqId);
        Map<UUID, UUID> chosen = new HashMap<>();
        jdbc.query("select part_id, invite_id from quote.part_selection where rfq_id = ?",
                row -> {
                    chosen.put(row.getObject(1, UUID.class), row.getObject(2, UUID.class));
                }, rfqId);
        Map<UUID, QuoteView> quotes = quoteReader.byInvite(Set.copyOf(chosen.values()), parts);
        List<Choice> choices = new ArrayList<>();
        List<String> unquoted = new ArrayList<>();
        for (VendorPart part : parts) {
            UUID inviteId = chosen.get(part.partId());
            QuoteView quote = inviteId == null ? null : quotes.get(inviteId);
            QuoteLineView line = quote == null ? null : quote.lines().stream()
                    .filter(candidate -> candidate.partId().equals(part.partId())).findFirst().orElse(null);
            if (line == null || line.unitPrice() == null || line.leadTimeDays() == null
                    || "CANNOT_MAKE".equals(line.feasibility())) {
                unquoted.add(part.label() + ": no vendor chosen");
            } else if (line.outdated()) {
                unquoted.add(part.label() + ": the chosen vendor quoted an older revision");
            } else {
                choices.add(new Choice(part, inviteId, line.unitPrice(), line.leadTimeDays()));
            }
        }
        return new Selection(choices, unquoted);
    }

    private void recalculate(Quotation quotation, List<QuotationLine> current) {
        BigDecimal parts = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        BigDecimal gst = BigDecimal.ZERO;
        BigDecimal lowest = null;
        for (QuotationLine line : current) {
            parts = parts.add(line.amount());
            cost = cost.add(line.costAmount());
            gst = gst.add(line.gstAmount());
            BigDecimal margin = line.actualMarginPercent();
            lowest = lowest == null || margin.compareTo(lowest) < 0 ? margin : lowest;
        }
        BigDecimal logistics = quotation.getLogisticsCharge();
        gst = gst.add(logistics.multiply(quotation.getLogisticsGstPercent()).divide(BigDecimal.valueOf(100), 2,
                RoundingMode.HALF_UP));
        BigDecimal subtotal = parts.add(logistics);
        quotation.totals(parts, subtotal, gst, subtotal.add(gst), cost, lowest);
    }

    private QuotationView view(Quotation quotation, List<QuotationLine> current, Map<UUID, VendorInvite> inviteById,
            LocalDate today, boolean mayPrepare, boolean mayApprove) {
        Map<UUID, VendorCandidate> vendorByInvite = new HashMap<>();
        for (QuotationLine line : current) {
            VendorInvite invite = inviteById.get(line.getInviteId());
            if (invite != null) {
                vendors.candidate(invite.getVendorId()).ifPresent(vendor -> vendorByInvite.put(line.getInviteId(),
                        vendor));
            }
        }
        List<QuotationLineView> lineViews = current.stream().map(line -> {
            VendorCandidate vendor = vendorByInvite.get(line.getInviteId());
            BigDecimal margin = line.actualMarginPercent();
            return new QuotationLineView(line.getId(), line.getPartId(), line.getPartLabel(), line.getPartRevision(),
                    line.getDescription(), line.getQuantity(), line.getInviteId(),
                    vendor == null ? null : vendor.vendorNumber(), vendor == null ? "Unknown vendor"
                    : vendor.companyName(), line.getVendorUnitCost(), line.getVendorLeadTimeDays(),
                    line.getMaterialPerUnit(), line.getInspectionPerUnit(), line.unitCost(), line.getMarginPercent(),
                    margin, line.getUnitPrice(), line.amount(), line.getGstPercent(), line.getLeadTimeDays(),
                    margin.compareTo(quotation.getApprovalThreshold()) < 0);
        }).toList();
        BigDecimal overall = quotation.getPartsTotal().signum() == 0 ? BigDecimal.ZERO
                : quotation.getPartsTotal().subtract(quotation.getCostTotal()).multiply(BigDecimal.valueOf(100))
                        .divide(quotation.getPartsTotal(), 2, RoundingMode.HALF_UP);
        boolean draft = quotation.getStatus() == Quotation.Status.DRAFT;
        boolean awaiting = quotation.getStatus() == Quotation.Status.AWAITING_APPROVAL;
        UUID me = Caller.userId().orElse(null);
        return new QuotationView(quotation.getId(), quotation.displayNumber(), quotation.getRevision(),
                quotation.getStatus().name(), statusName(quotation.getStatus()), quotation.getValidUntil(),
                quotation.getPaymentTerms(), quotation.getDeliveryTerms(), quotation.getNotes(),
                quotation.getLogisticsCharge(), quotation.getLogisticsGstPercent(), quotation.getPartsTotal(),
                quotation.getSubtotal(), quotation.getGstAmount(), quotation.getTotal(), quotation.getCostTotal(),
                overall, quotation.getLowestMarginPercent(), quotation.getApprovalThreshold(),
                quotation.needsApproval(), quotation.getApprovalRequestedAt(),
                name(quotation.getApprovalRequestedBy()), quotation.getApprovedAt(), name(quotation.getApprovedBy()),
                quotation.getApprovalNote(), quotation.getReturnedNote(), quotation.getSentAt(),
                name(quotation.getSentBy()), quotation.getPdfFileId(), quotation.getDecidedAt(),
                quotation.getDecisionNote(), quotation.getStatus() == Quotation.Status.SENT
                && quotation.expired(today), draft && mayPrepare, draft && mayPrepare,
                awaiting && mayApprove && !Objects.equals(me, quotation.getApprovalRequestedBy()),
                draft && mayPrepare, lineViews);
    }

    static String statusName(Quotation.Status status) {
        return switch (status) {
            case DRAFT -> "Draft";
            case AWAITING_APPROVAL -> "Awaiting approval";
            case SENT -> "Sent";
            case ACCEPTED -> "Accepted";
            case REJECTED -> "Rejected";
            case REVISION_REQUESTED -> "Revision requested";
            case SUPERSEDED -> "Replaced by a revision";
            case CLOSED -> "Closed";
        };
    }

    private Map<String, Object> auditView(Quotation quotation, List<QuotationLine> current) {
        Map<String, Object> view = quotation.auditView();
        view.put("lines", current.stream().sorted(Comparator.comparingInt(QuotationLine::getPosition))
                .map(QuotationLine::auditView).toList());
        return view;
    }

    private QuotingRfq staffRfq(UUID rfqId) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        rfqCards.rfq(rfqId); // checks rfq:view
        return quoting.rfq(rfqId);
    }

    private Quotation quotation(UUID rfqId, UUID quotationId) {
        return quotations.findByIdAndRfqId(quotationId, rfqId).orElseThrow(() -> new BusinessException(
                "QUOTATION_NOT_FOUND", HttpStatus.NOT_FOUND, "Quotation not found"));
    }

    private static void requireDraft(Quotation quotation) {
        if (quotation.getStatus() != Quotation.Status.DRAFT) {
            throw new BusinessException("QUOTATION_NOT_DRAFT", HttpStatus.CONFLICT,
                    "Only a draft quotation can be changed or sent");
        }
    }

    private static void requireAwaitingApproval(Quotation quotation) {
        if (quotation.getStatus() != Quotation.Status.AWAITING_APPROVAL) {
            throw new BusinessException("QUOTATION_NOT_AWAITING_APPROVAL", HttpStatus.CONFLICT,
                    "This quotation is not waiting for approval");
        }
    }

    static RecordRef ref(QuotingRfq rfq) {
        return new RecordRef(rfq.id(), rfq.customerId(), rfq.number() + " · " + rfq.companyName() + " · "
                + rfq.title(), "/backoffice/leads/" + rfq.id());
    }

    private String name(UUID userId) {
        return userId == null ? null : users.find(userId).map(Contact::displayName).orElse(null);
    }

    private void email(String to, String subject, String body) {
        if (to != null && !to.isBlank()) {
            AfterCommit.run(() -> notifications.send(new EmailMessage(to, subject, body)));
        }
    }

    static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** INR with Indian digit grouping, for example 2,08,872.00. */
    static String money(BigDecimal amount) {
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount.setScale(2, RoundingMode.HALF_UP);
        String digits = value.abs().toPlainString();
        String whole = digits.substring(0, digits.indexOf('.'));
        String fraction = digits.substring(digits.indexOf('.'));
        StringBuilder grouped = new StringBuilder();
        int length = whole.length();
        if (length <= 3) {
            grouped.append(whole);
        } else {
            String head = whole.substring(0, length - 3);
            String tail = whole.substring(length - 3);
            for (int index = 0; index < head.length(); index++) {
                if (index > 0 && (head.length() - index) % 2 == 0) {
                    grouped.append(',');
                }
                grouped.append(head.charAt(index));
            }
            grouped.append(',').append(tail);
        }
        return (value.signum() < 0 ? "-" : "") + grouped + fraction;
    }

    static String percent(BigDecimal value) {
        if (value == null) {
            return "0";
        }
        DecimalFormat format = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
        return format.format(value);
    }
}
