package com.efactory.hub.rfq.internal;

import com.efactory.hub.customer.CustomerDirectory;
import com.efactory.hub.customer.CustomerDirectory.CustomerCard;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.PartRevised;
import com.efactory.hub.rfq.RfqSubmitted;
import com.efactory.hub.rfq.internal.RfqInputs.EnquiryInput;
import com.efactory.hub.rfq.internal.RfqInputs.PartRevisionInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqClientInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqDetailsInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqFileInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqPartInput;
import com.efactory.hub.rfq.internal.RfqViews.RfqCustomerChoice;
import com.efactory.hub.rfq.internal.RfqViews.RfqDetail;
import com.efactory.hub.rfq.internal.RfqViews.RfqEngineerChoice;
import com.efactory.hub.rfq.internal.RfqViews.RfqSummary;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.text.SearchTerms;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.GateResult;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Enquiries and RFQs (EP-14): customers raise multi-part RFQs in the portal (ST-14.3), Sales captures enquiries
 * and verifies them (ST-14.1, ST-14.2), parts are revised in engineering (ST-14.4), and RFQs reaching review are
 * assigned to the least loaded engineer (ST-14.5). Every change is audit-logged.
 */
@Service
class RfqService {

    /** Review SLA, as on the review-rfq task in workflows.yml (D-43). */
    static final Duration REVIEW_SLA = Duration.ofDays(2);

    private final RfqRepository rfqs;
    private final PartRepository parts;
    private final PartRevisionRepository revisions;
    private final RevisionFileRepository revisionFiles;
    private final RfqStatusHistoryRepository history;
    private final RfqRules rules;
    private final RfqPresenter presenter;
    private final WorkflowEngine workflow;
    private final CustomerDirectory customers;
    private final UserDirectory users;
    private final BusinessNumbers numbers;
    private final AuditTrail audit;
    private final NotificationSender notifications;
    private final ApplicationEventPublisher events;

    RfqService(RfqRepository rfqs, PartRepository parts, PartRevisionRepository revisions,
            RevisionFileRepository revisionFiles, RfqStatusHistoryRepository history, RfqRules rules,
            RfqPresenter presenter, WorkflowEngine workflow, CustomerDirectory customers, UserDirectory users,
            BusinessNumbers numbers, AuditTrail audit, NotificationSender notifications,
            ApplicationEventPublisher events) {
        this.rfqs = rfqs;
        this.parts = parts;
        this.revisions = revisions;
        this.revisionFiles = revisionFiles;
        this.history = history;
        this.rules = rules;
        this.presenter = presenter;
        this.workflow = workflow;
        this.customers = customers;
        this.users = users;
        this.numbers = numbers;
        this.audit = audit;
        this.notifications = notifications;
        this.events = events;
    }

    // ---- Reading ------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<RfqSummary> mine() {
        UUID customerId = Caller.requireTenant(Audience.CUSTOMER);
        return rfqs.findByCustomerIdOrderByCreatedAtDesc(customerId).stream().map(presenter::summary).toList();
    }

    @Transactional(readOnly = true)
    public List<RfqSummary> list(RfqStatus status, String text, boolean mine) {
        RfqRules.requireStaff(Permissions.RFQ_VIEW);
        SearchTerms search = SearchTerms.of(text);
        return rfqs.search(status, mine ? Caller.requireUserId() : null, search == null ? null : search.like(),
                search == null ? null : search.digits()).stream().map(presenter::summary).toList();
    }

    @Transactional(readOnly = true)
    public RfqDetail detail(UUID rfqId) {
        return presenter.detail(rules.visible(rfqId));
    }

    // ---- Creating -----------------------------------------------------------------------------------

    /** A customer starts an RFQ (ST-14.3); refused with the gate's code until KYC, NDA and MSA are done (ST-08.3). */
    @Transactional
    public RfqDetail createDraft() {
        if (!RfqRules.isCustomer()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.RFQ_RAISE);
        UUID customerId = Caller.requireTenant(Audience.CUSTOMER);
        GateResult access = customers.rfqAccess(customerId);
        if (!access.passed()) {
            throw new BusinessException(access.code(), HttpStatus.CONFLICT, access.message(),
                    Map.of("missing", access.missing()));
        }
        CustomerCard customer = customers.find(customerId).orElseThrow(Caller::forbidden);
        Rfq rfq = rfqs.save(Rfq.draft(customerId, customer.companyName(), customer.gstin(), customer.contactName(),
                customer.email(), customer.mobile(), customer.rmUserId()));
        audit.record("RFQ_CREATED", "rfq", rfq.getId(), customerId, null, rfq.auditView());
        return presenter.detail(rfq);
    }

    /** Sales captures an enquiry for a client, registered or not (ST-14.1); it gets a Lead Number. */
    @Transactional
    public RfqDetail createEnquiry(EnquiryInput input) {
        RfqRules.requireStaff(Permissions.RFQ_INTAKE);
        UUID me = Caller.requireUserId();
        Rfq rfq = Rfq.enquiry(numbers.next(NumberType.LEAD), me);
        applyClient(rfq, input.client());
        rfq.details(input.details().title().trim(), clean(input.details().requirements()),
                clean(input.details().poNumber()), null);
        customers.match(rfq.getGstin(), rfq.getContactEmail()).ifPresent(card -> rfq.linkCustomer(card.id()));
        rfqs.save(rfq);
        if (input.details().poFileId() != null) {
            rfq.details(rfq.getTitle(), rfq.getRequirements(), rfq.getPoNumber(),
                    rules.requireUsableFile(rfq, input.details().poFileId()).id());
        }
        history.save(new RfqStatusHistory(rfq.getId(), null, RfqStatus.LEAD_CREATED, null, Instant.now(), me));
        workflow.openTask(RfqRules.WORKFLOW, RfqRules.ref(rfq), "verify-enquiry", "Verify enquiry details",
                Permissions.RFQ_INTAKE, Duration.ofDays(1), List.of("FACTORY_HUB_ADMIN"));
        audit.record("ENQUIRY_CREATED", "rfq", rfq.getId(), rfq.getCustomerId(), null, rfq.auditView());
        return presenter.detail(rfq);
    }

    @Transactional
    public void deleteDraft(UUID rfqId) {
        Rfq rfq = rules.visible(rfqId);
        if (!RfqRules.isCustomer() || rfq.getStatus() != RfqStatus.DRAFT) {
            throw new BusinessException("RFQ_NOT_DRAFT", HttpStatus.CONFLICT, "Only a draft RFQ can be deleted");
        }
        Caller.requirePermission(Permissions.RFQ_RAISE);
        for (Part part : parts.findByRfqIdOrderByPosition(rfqId)) {
            deletePartRows(part);
        }
        audit.record("RFQ_DRAFT_DELETED", "rfq", rfq.getId(), rfq.getCustomerId(), rfq.auditView(), null);
        rfqs.delete(rfq);
    }

    // ---- Details --------------------------------------------------------------------------------------

    @Transactional
    public RfqDetail saveDetails(UUID rfqId, RfqDetailsInput input) {
        Rfq rfq = rules.visible(rfqId);
        RfqRules.requireEdit(rfq);
        Map<String, Object> before = rfq.auditView();
        UUID poFileId = input.poFileId() == null ? null : rules.requireUsableFile(rfq, input.poFileId()).id();
        rfq.details(input.title().trim(), clean(input.requirements()), clean(input.poNumber()), poFileId);
        audit.record("RFQ_UPDATED", "rfq", rfq.getId(), rfq.getCustomerId(), before, rfq.auditView());
        return presenter.detail(rfq);
    }

    /** Sales corrects the client details of an enquiry it captured (FR-OR-02). */
    @Transactional
    public RfqDetail saveClient(UUID rfqId, RfqClientInput input) {
        Rfq rfq = rules.visible(rfqId);
        RfqRules.requireStaff(Permissions.RFQ_INTAKE);
        if (rfq.getSource() != Rfq.Source.SALES) {
            throw new BusinessException("CLIENT_FROM_ACCOUNT", HttpStatus.CONFLICT,
                    "Client details of a portal RFQ come from the customer's account");
        }
        RfqRules.requireEdit(rfq);
        Map<String, Object> before = rfq.auditView();
        applyClient(rfq, input);
        audit.record("RFQ_CLIENT_UPDATED", "rfq", rfq.getId(), rfq.getCustomerId(), before, rfq.auditView());
        return presenter.detail(rfq);
    }

    /** Sales links an enquiry to the client's customer account, or unlinks a wrong one. */
    @Transactional
    public RfqDetail linkCustomer(UUID rfqId, UUID customerId) {
        Rfq rfq = rules.visible(rfqId);
        RfqRules.requireStaff(Permissions.RFQ_INTAKE);
        if (rfq.getSource() != Rfq.Source.SALES || !RfqStatus.INTAKE.contains(rfq.getStatus())) {
            throw new BusinessException("CUSTOMER_LINK_FIXED", HttpStatus.CONFLICT,
                    "The customer can only be changed on a Sales enquiry before engineering");
        }
        if (customerId != null && customers.find(customerId).isEmpty()) {
            throw new BusinessException("CUSTOMER_NOT_FOUND", HttpStatus.NOT_FOUND, "Customer not found");
        }
        Map<String, Object> before = rfq.auditView();
        rfq.linkCustomer(customerId);
        audit.record(customerId == null ? "RFQ_CUSTOMER_UNLINKED" : "RFQ_CUSTOMER_LINKED", "rfq", rfq.getId(),
                customerId, before, rfq.auditView());
        return presenter.detail(rfq);
    }

    @Transactional(readOnly = true)
    public List<RfqCustomerChoice> customerChoices(String text) {
        RfqRules.requireStaff(Permissions.RFQ_INTAKE);
        return customers.search(text).stream().map(card -> new RfqCustomerChoice(card.id(), card.companyName(),
                card.leadNumber(), card.customerNumber(), card.gstin(), card.statusName())).toList();
    }

    // ---- Parts and revisions --------------------------------------------------------------------------

    /** Adds a part: in place before engineering, or as a change in engineering (ST-14.4). */
    @Transactional
    public RfqDetail addPart(UUID rfqId, RfqPartInput input) {
        Rfq rfq = rules.visible(rfqId);
        boolean engineering = RfqStatus.ENGINEERING.contains(rfq.getStatus());
        if (engineering) {
            RfqRules.requireRevise(rfq);
        } else {
            RfqRules.requireEdit(rfq);
        }
        int position = parts.findByRfqIdOrderByPosition(rfqId).stream().mapToInt(Part::getPosition).max()
                .orElse(0) + 1;
        Part part = parts.save(new Part(rfqId, position));
        PartRevision revision = new PartRevision(part.getId(), 1, engineering ? "Part added" : null);
        writeRevision(rfq, revision, input);
        audit.record("RFQ_PART_ADDED", "rfq", rfq.getId(), rfq.getCustomerId(), null, revision.auditView());
        if (engineering) {
            revised(rfq, part, revision);
        }
        return presenter.detail(rfq);
    }

    /** Edits a part in place before engineering. */
    @Transactional
    public RfqDetail updatePart(UUID rfqId, UUID partId, RfqPartInput input) {
        Rfq rfq = rules.visible(rfqId);
        RfqRules.requireEdit(rfq);
        Part part = part(rfqId, partId);
        PartRevision revision = revisions.findByPartIdAndRevision(partId, part.getCurrentRevision()).orElseThrow();
        Map<String, Object> before = revision.auditView();
        revisionFiles.deleteAll(revisionFiles.findByRevisionIdOrderByAddedAt(revision.getId()));
        revisionFiles.flush();
        writeRevision(rfq, revision, input);
        audit.record("RFQ_PART_UPDATED", "rfq", rfq.getId(), rfq.getCustomerId(), before, revision.auditView());
        return presenter.detail(rfq);
    }

    /** A new revision of a part in engineering, with a change note (ST-14.4). Earlier revisions stay as they were. */
    @Transactional
    public RfqDetail revisePart(UUID rfqId, UUID partId, PartRevisionInput input) {
        Rfq rfq = rules.visible(rfqId);
        RfqRules.requireRevise(rfq);
        Part part = part(rfqId, partId);
        if (part.isRemoved()) {
            throw new BusinessException("PART_REMOVED", HttpStatus.CONFLICT, "This part was removed from the RFQ");
        }
        int next = part.getCurrentRevision() + 1;
        PartRevision revision = new PartRevision(partId, next, input.changeNote().trim());
        writeRevision(rfq, revision, input.part());
        part.revised(next);
        audit.record("RFQ_PART_REVISED", "rfq", rfq.getId(), rfq.getCustomerId(), null, revision.auditView());
        revised(rfq, part, revision);
        return presenter.detail(rfq);
    }

    /** Removes a part: deleted before engineering; in engineering kept, marked removed, as a change. */
    @Transactional
    public RfqDetail removePart(UUID rfqId, UUID partId) {
        Rfq rfq = rules.visible(rfqId);
        Part part = part(rfqId, partId);
        if (RfqStatus.ENGINEERING.contains(rfq.getStatus())) {
            RfqRules.requireRevise(rfq);
            part.remove();
            PartRevision current = revisions.findByPartIdAndRevision(partId, part.getCurrentRevision()).orElseThrow();
            audit.record("RFQ_PART_REMOVED", "rfq", rfq.getId(), rfq.getCustomerId(), current.auditView(), null);
            events.publishEvent(new PartRevised(rfq.getId(), part.getId(), part.getCurrentRevision(), "Part removed"));
            tellEngineering(rfq, "Part removed from " + number(rfq), part.label() + " " + current.getName()
                    + " was removed from the RFQ. Anonymised drawings must be released again before vendors see "
                    + "the change.");
        } else {
            RfqRules.requireEdit(rfq);
            audit.record("RFQ_PART_REMOVED", "rfq", rfq.getId(), rfq.getCustomerId(), Map.of("partId", partId),
                    null);
            deletePartRows(part);
        }
        return presenter.detail(rfq);
    }

    private void writeRevision(Rfq rfq, PartRevision revision, RfqPartInput input) {
        revision.data(input.name().trim(), clean(input.customerPartNumber()), clean(input.material()),
                input.quantity(), clean(input.tolerance()), clean(input.notes()));
        revisions.save(revision);
        Set<UUID> seen = new LinkedHashSet<>();
        Instant now = Instant.now();
        UUID me = Caller.requireUserId();
        for (RfqFileInput file : input.files()) {
            RevisionFile.Kind kind = kind(file.kind());
            if (!seen.add(file.fileId())) {
                continue;
            }
            rules.requireUsableFile(rfq, file.fileId());
            revisionFiles.save(new RevisionFile(revision.getId(), kind, file.fileId(), now, me));
        }
    }

    private void revised(Rfq rfq, Part part, PartRevision revision) {
        events.publishEvent(new PartRevised(rfq.getId(), part.getId(), revision.getRevision(),
                revision.getChangeNote()));
        tellEngineering(rfq, part.label() + " revised on " + number(rfq), part.label() + " " + revision.getName()
                + " is now at revision " + revision.getRevision() + ": " + revision.getChangeNote()
                + ". Anonymised drawings must be released again before vendors see the change.");
    }

    private void deletePartRows(Part part) {
        for (PartRevision revision : revisions.findByPartIdOrderByRevisionDesc(part.getId())) {
            revisionFiles.deleteAll(revisionFiles.findByRevisionIdOrderByAddedAt(revision.getId()));
            revisions.delete(revision);
        }
        revisionFiles.flush();
        revisions.flush();
        parts.delete(part);
    }

    private Part part(UUID rfqId, UUID partId) {
        return parts.findByIdAndRfqId(partId, rfqId).orElseThrow(() -> new BusinessException("PART_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Part not found"));
    }

    private static RevisionFile.Kind kind(String value) {
        try {
            return RevisionFile.Kind.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new BusinessException("FILE_KIND_UNKNOWN", HttpStatus.BAD_REQUEST, "Unknown file kind: " + value);
        }
    }

    // ---- Workflow -------------------------------------------------------------------------------------

    /**
     * Performs an enquiry action (submit, verify-details, return-details, resubmit, details-corrected, withdraw,
     * archive). Reaching In back office review assigns the RFQ to an engineer and starts the review SLA.
     */
    @Transactional
    public RfqDetail act(UUID rfqId, String action, String reason) {
        Rfq rfq = rules.visible(rfqId);
        RfqStatus from = rfq.getStatus();
        String cleanReason = clean(reason);
        RfqStatus to = RfqStatus.valueOf(workflow.perform(RfqRules.WORKFLOW, action, RfqRules.ref(rfq), from.name(),
                cleanReason));
        Map<String, Object> before = rfq.auditView();
        Instant now = Instant.now();
        rfq.moveTo(to);
        if (rfq.getLeadNumber() == null) {
            rfq.leadNumber(numbers.next(NumberType.LEAD));
        }
        history.save(new RfqStatusHistory(rfq.getId(), from, to, cleanReason, now, Caller.requireUserId()));
        if (to == RfqStatus.IN_REVIEW && from != RfqStatus.IN_REVIEW) {
            enterReview(rfq, now);
        }
        audit.record("RFQ_STATUS_CHANGED", "rfq", rfq.getId(), rfq.getCustomerId(), before, rfq.auditView());
        switch (action) {
            case "return-details" -> tellClient(rfq, "Please correct your enquiry " + number(rfq),
                    "factoryHub needs more or corrected details before your enquiry " + number(rfq) + " (\""
                            + rfq.getTitle() + "\") can go to our engineers:\n\n" + cleanReason
                            + "\n\nReply to your factoryHub contact, or sign in to factoryHub to correct it.");
            case "archive" -> tellClient(rfq, "Your enquiry " + number(rfq) + " is closed",
                    "factoryHub has closed your enquiry " + number(rfq) + " (\"" + rfq.getTitle() + "\"):\n\n"
                            + cleanReason);
            case "withdraw" -> tellEngineering(rfq, number(rfq) + " withdrawn by the customer",
                    "The customer withdrew " + number(rfq) + " (\"" + rfq.getTitle() + "\"): " + cleanReason);
            default -> {
            }
        }
        return presenter.detail(rfq);
    }

    private void enterReview(Rfq rfq, Instant now) {
        rfq.submitted(now, now.plus(REVIEW_SLA));
        rfq.salesOwner(customers.find(rfq.getCustomerId()).map(CustomerCard::rmUserId).orElse(null));
        if (rfq.getEngineerUserId() == null) {
            leastLoadedEngineer().ifPresent(engineer -> rfq.engineer(engineer.userId()));
        }
        events.publishEvent(new RfqSubmitted(rfq.getId(), rfq.getLeadNumber(), rfq.getCustomerId()));
        tellClient(rfq, "We have your RFQ " + number(rfq), "Thank you. Your RFQ " + number(rfq) + " (\""
                + rfq.getTitle() + "\") is with factoryHub's engineers for review. We will contact you if we have "
                + "questions, and send your quotation through factoryHub.");
        if (rfq.getEngineerUserId() != null) {
            users.find(rfq.getEngineerUserId()).ifPresent(engineer -> email(engineer.email(),
                    "RFQ to review: " + number(rfq), "You have a new RFQ to review: " + number(rfq) + ", "
                            + rfq.getCompanyName() + " (\"" + rfq.getTitle() + "\"). Review is due within "
                            + REVIEW_SLA.toDays() + " days. Open it in factoryHub under Leads & RFQs."));
        }
    }

    // ---- Engineer assignment (ST-14.5) ----------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<RfqEngineerChoice> engineers() {
        RfqRules.requireStaff(Permissions.RFQ_VIEW);
        return users.activeStaffWithPermission(Permissions.RFQ_ENGINEER).stream()
                .map(contact -> new RfqEngineerChoice(contact.userId(), contact.displayName(),
                        rfqs.countByEngineerUserIdAndStatusIn(contact.userId(), RfqStatus.REVIEW_LOAD)))
                .sorted(Comparator.comparingLong(RfqEngineerChoice::openReviews)
                        .thenComparing(RfqEngineerChoice::name))
                .toList();
    }

    @Transactional
    public RfqDetail assignEngineer(UUID rfqId, UUID userId) {
        Rfq rfq = rules.visible(rfqId);
        RfqRules.requireStaff(Permissions.RFQ_ASSIGN);
        if (!RfqStatus.ENGINEERING.contains(rfq.getStatus())) {
            throw new BusinessException("RFQ_NOT_IN_ENGINEERING", HttpStatus.CONFLICT,
                    "An engineer is assigned once the RFQ is in back office review");
        }
        Contact engineer = users.activeStaffWithPermission(Permissions.RFQ_ENGINEER).stream()
                .filter(contact -> contact.userId().equals(userId)).findFirst()
                .orElseThrow(() -> new BusinessException("NOT_AN_ENGINEER", HttpStatus.BAD_REQUEST,
                        "Choose an active engineer"));
        Map<String, Object> before = rfq.auditView();
        rfq.engineer(engineer.userId());
        audit.record("RFQ_ENGINEER_ASSIGNED", "rfq", rfq.getId(), rfq.getCustomerId(), before, rfq.auditView());
        email(engineer.email(), "RFQ assigned to you: " + number(rfq), "You have been assigned " + number(rfq)
                + ", " + rfq.getCompanyName() + " (\"" + rfq.getTitle() + "\"). Open it in factoryHub under "
                + "Leads & RFQs.");
        return presenter.detail(rfq);
    }

    /**
     * The Back Office Engineer with the fewest RFQs in review (D-43; matching by skill comes later). Admins also
     * hold rfq:engineer, so they are chosen only when no engineer exists.
     */
    private java.util.Optional<RfqEngineerChoice> leastLoadedEngineer() {
        List<Contact> candidates = users.activeWithAnyRole(List.of(ENGINEER_ROLE));
        if (candidates.isEmpty()) {
            candidates = users.activeStaffWithPermission(Permissions.RFQ_ENGINEER);
        }
        return candidates.stream()
                .map(contact -> new RfqEngineerChoice(contact.userId(), contact.displayName(),
                        rfqs.countByEngineerUserIdAndStatusIn(contact.userId(), RfqStatus.REVIEW_LOAD)))
                .min(Comparator.comparingLong(RfqEngineerChoice::openReviews)
                        .thenComparing(RfqEngineerChoice::name));
    }

    static final String ENGINEER_ROLE = "FACTORY_HUB_ENGINEER";

    // ---- Linking a registering client (FR-OR-01) ------------------------------------------------------

    /** Links waiting Sales enquiries to a customer who just registered, by contact email or GSTIN. */
    @Transactional
    public void linkRegisteredCustomer(UUID customerId) {
        CustomerCard card = customers.find(customerId).orElse(null);
        if (card == null) {
            return;
        }
        for (Rfq rfq : rfqs.findUnlinked(RfqStatus.INTAKE)) {
            boolean sameEmail = rfq.getContactEmail() != null && rfq.getContactEmail().equalsIgnoreCase(card.email());
            boolean sameGstin = rfq.getGstin() != null && rfq.getGstin().equalsIgnoreCase(card.gstin());
            if (!sameEmail && !sameGstin) {
                continue;
            }
            Map<String, Object> before = rfq.auditView();
            rfq.linkCustomer(customerId);
            audit.recordSystem("RFQ_CUSTOMER_LINKED", "rfq", rfq.getId(), customerId, before, rfq.auditView());
            if (rfq.getSalesOwnerId() != null) {
                users.find(rfq.getSalesOwnerId()).ifPresent(owner -> email(owner.email(),
                        card.companyName() + " registered: " + number(rfq), card.companyName() + " registered "
                                + "on factoryHub and is now linked to your enquiry " + number(rfq) + ". It can go to "
                                + "engineering once their KYC is verified and the NDA and MSA are signed."));
            }
        }
    }

    // ---- Helpers ---------------------------------------------------------------------------------------

    private void applyClient(Rfq rfq, RfqClientInput client) {
        rfq.client(client.companyName().trim(), upper(client.gstin()), clean(client.contactName()),
                client.contactEmail() == null || client.contactEmail().isBlank() ? null
                        : client.contactEmail().trim().toLowerCase(Locale.ROOT),
                clean(client.contactMobile()));
    }

    /** The client: the contact on the enquiry and, once linked, the customer's own users. */
    private void tellClient(Rfq rfq, String subject, String body) {
        Set<String> to = new LinkedHashSet<>();
        if (rfq.getContactEmail() != null) {
            to.add(rfq.getContactEmail());
        }
        if (rfq.getCustomerId() != null) {
            users.companyEditors(rfq.getCustomerId()).forEach(contact -> to.add(contact.email()));
        }
        to.forEach(address -> email(address, subject, body));
    }

    /** The assigned engineer and the Sales owner. */
    private void tellEngineering(Rfq rfq, String subject, String body) {
        List<UUID> people = new ArrayList<>();
        people.add(rfq.getEngineerUserId());
        people.add(rfq.getSalesOwnerId());
        people.stream().filter(Objects::nonNull).distinct()
                .forEach(id -> users.find(id).ifPresent(person -> email(person.email(), subject, body)));
    }

    private void email(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            return;
        }
        AfterCommit.run(() -> notifications.send(new EmailMessage(to, subject, body)));
    }

    private static String number(Rfq rfq) {
        return rfq.getLeadNumber() == null ? "your RFQ" : rfq.getLeadNumber();
    }

    static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String upper(String value) {
        String cleaned = clean(value);
        return cleaned == null ? null : cleaned.toUpperCase(Locale.ROOT);
    }
}
