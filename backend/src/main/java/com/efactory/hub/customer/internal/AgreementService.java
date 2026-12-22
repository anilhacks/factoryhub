package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.internal.AccountViews.AccountView;
import com.efactory.hub.documents.DocumentTemplates;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.documents.GeneratedDocument;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.WorkflowEngine;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * NDA and MSA (ST-08.1, ST-08.2, ST-03.5, D-31): generated from the current templates, signed by the
 * customer (an uploaded signed copy until e-sign is chosen, O-12), verified by Sales with validity dates or
 * rejected with a reason, and renewed before they run out. An agreement that runs out closes the RFQ gate.
 */
@Service
class AgreementService {

    private static final Logger log = LoggerFactory.getLogger(AgreementService.class);
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final List<String> ESCALATE = List.of("FACTORY_HUB_ADMIN");
    private static final Set<CustomerStatus> SIGNING_OPEN = EnumSet.of(CustomerStatus.AGREEMENTS_PENDING,
            CustomerStatus.ACCOUNT_ACTIVE, CustomerStatus.FIRST_ORDER_IN_PROGRESS,
            CustomerStatus.ACTIVE_VERIFIED_PARTNER);

    private final CustomerLookup lookup;
    private final CustomerRepository customers;
    private final AgreementRepository agreements;
    private final CustomerAddressRepository addresses;
    private final CustomerContactRepository contacts;
    private final CustomerTransitions transitions;
    private final AccountRules rules;
    private final AccountViews views;
    private final DocumentTemplates templates;
    private final Files files;
    private final WorkflowEngine workflow;
    private final AuditTrail audit;
    private final UserDirectory directory;
    private final NotificationSender notifications;
    private final AgreementProperties properties;
    private final String salesInbox;

    AgreementService(CustomerLookup lookup, CustomerRepository customers, AgreementRepository agreements,
            CustomerAddressRepository addresses, CustomerContactRepository contacts, CustomerTransitions transitions,
            AccountRules rules, AccountViews views, DocumentTemplates templates, Files files, WorkflowEngine workflow,
            AuditTrail audit, UserDirectory directory, NotificationSender notifications,
            AgreementProperties properties, @Value("${factoryhub.inbox.sales}") String salesInbox) {
        this.lookup = lookup;
        this.customers = customers;
        this.agreements = agreements;
        this.addresses = addresses;
        this.contacts = contacts;
        this.transitions = transitions;
        this.rules = rules;
        this.views = views;
        this.templates = templates;
        this.files = files;
        this.workflow = workflow;
        this.audit = audit;
        this.directory = directory;
        this.notifications = notifications;
        this.properties = properties;
        this.salesInbox = salesInbox;
    }

    // ---- Back office -----------------------------------------------------------------------------------

    /** ST-08.1: generates the NDA and MSA from the current templates and asks the customer to sign them. */
    @Transactional
    public AccountView send(UUID customerId) {
        CustomerLookup.requireManager();
        Customer customer = lookup.byId(customerId);
        transitions.move(customer, "send-agreements", null);
        for (Agreement.Kind kind : Agreement.Kind.values()) {
            generate(customer, kind, 1);
        }
        workflow.closeTasks(customerId, "send-agreements", "Sent");
        tellCustomer(customer, "Please sign your factoryHub NDA and MSA", """
                factoryHub has prepared the mutual NDA and the master services agreement for %s.

                Sign in to factoryHub, open Agreements, download both, sign them and upload the signed copies.
                You can send enquiries once both are signed and checked.
                """.formatted(customer.getCompanyName()));
        return views.account(customer);
    }

    /** Starts a renewal: a new revision for the customer to sign; the current one stays in force meanwhile. */
    @Transactional
    public AccountView renew(UUID customerId, Agreement.Kind kind) {
        CustomerLookup.requireManager();
        Customer customer = lookup.byId(customerId);
        if (!AccountRules.MAY_RAISE_RFQ.contains(customer.getStatus())) {
            throw new BusinessException("RENEWAL_NOT_OPEN", HttpStatus.CONFLICT,
                    "Agreements are renewed once the account is active");
        }
        Agreement current = rules.current(customerId).get(kind);
        if (current != null && (current.getStatus() == Agreement.Status.SENT
                || current.getStatus() == Agreement.Status.SIGNED || current.getStatus() == Agreement.Status.REJECTED)) {
            throw new BusinessException("RENEWAL_IN_PROGRESS", HttpStatus.CONFLICT,
                    "A new " + kind.title() + " is already waiting to be signed");
        }
        generate(customer, kind, current == null ? 1 : current.getRevision() + 1);
        tellCustomer(customer, "Please sign your renewed " + kind.title(), """
                factoryHub has prepared a renewed %s for %s.

                Sign in to factoryHub, open Agreements, download it, sign it and upload the signed copy.
                """.formatted(kind.title(), customer.getCompanyName()));
        return views.account(customer);
    }

    /** ST-08.2: approves a signed copy with its validity dates, or rejects it with a reason. */
    @Transactional
    public AccountView decide(UUID customerId, UUID agreementId, AgreementDecisionInput input) {
        CustomerLookup.requireManager();
        Customer customer = lookup.byId(customerId);
        Agreement agreement = agreement(customerId, agreementId);
        if (agreement.getStatus() != Agreement.Status.SIGNED) {
            throw new BusinessException("AGREEMENT_NOT_SIGNED", HttpStatus.CONFLICT,
                    "There is no signed copy waiting to be checked");
        }
        UUID by = Caller.requireUserId();
        Instant now = Instant.now();
        Map<String, Object> before = agreement.auditView();
        if (input.approve()) {
            LocalDate from = input.validFrom() != null ? input.validFrom() : AccountRules.today();
            LocalDate until = input.validUntil() != null ? input.validUntil() : from.plus(properties.validity());
            if (!until.isAfter(from)) {
                throw new BusinessException("VALIDITY_INVALID", HttpStatus.BAD_REQUEST,
                        "The end date must be after the start date");
            }
            agreement.verified(from, until, by, now);
            audit.record("AGREEMENT_VERIFIED", "customer", customerId, customerId, before, agreement.auditView());
            for (Agreement older : agreements.findByCustomerIdOrderByKindAscRevisionDesc(customerId)) {
                if (older.getKind() == agreement.getKind() && older.getRevision() < agreement.getRevision()
                        && (older.getStatus() == Agreement.Status.VERIFIED
                                || older.getStatus() == Agreement.Status.EXPIRED)) {
                    Map<String, Object> olderBefore = older.auditView();
                    older.superseded();
                    audit.record("AGREEMENT_SUPERSEDED", "customer", customerId, customerId, olderBefore,
                            older.auditView());
                }
            }
            workflow.closeTasks(customerId, renewTask(agreement.getKind()), "Renewed");
        } else {
            String reason = KycService.clean(input.reason());
            if (reason == null) {
                throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST,
                        "Say what is wrong with the signed copy so the customer can correct it");
            }
            agreement.rejected(reason, by, now);
            audit.record("AGREEMENT_REJECTED", "customer", customerId, customerId, before, agreement.auditView());
            tellCustomer(customer, "Your signed " + agreement.getKind().title() + " needs correction", """
                    factoryHub could not accept the signed %s of %s:

                    %s

                    Sign in to factoryHub, open Agreements and upload a corrected signed copy.
                    """.formatted(agreement.getKind().title(), customer.getCompanyName(), reason));
        }
        agreements.flush();
        boolean anyWaiting = agreements.findByCustomerIdOrderByKindAscRevisionDesc(customerId).stream()
                .anyMatch(found -> found.getStatus() == Agreement.Status.SIGNED);
        if (!anyWaiting) {
            workflow.closeTasks(customerId, "check-agreements", "Checked");
        }
        if (customer.getStatus() == CustomerStatus.AGREEMENTS_PENDING
                && rules.inForce(customerId).size() == Agreement.Kind.values().length) {
            workflow.openTask(CustomerTransitions.WORKFLOW, CustomerTransitions.ref(customer), "activate-account",
                    "Activate customer account", Permissions.CUSTOMER_MANAGE, Duration.ofDays(1), ESCALATE);
        }
        return views.account(customer);
    }

    // ---- Customer side ---------------------------------------------------------------------------------

    /** The customer uploads the signed copy (the fallback to e-sign, D-31). */
    @Transactional
    public AccountView uploadSignedCopy(UUID agreementId, UUID fileId) {
        Customer customer = lookup.own();
        Caller.requirePermission(Permissions.COMPANY_EDIT);
        if (!SIGNING_OPEN.contains(customer.getStatus())) {
            throw new BusinessException("AGREEMENT_LOCKED", HttpStatus.CONFLICT,
                    "Agreements cannot be signed for this account now");
        }
        Agreement agreement = agreement(customer.getId(), agreementId);
        Agreement current = rules.current(customer.getId()).get(agreement.getKind());
        if (current != agreement || !agreement.awaitingSignedCopy()) {
            throw new BusinessException("AGREEMENT_NOT_AWAITING", HttpStatus.CONFLICT,
                    "This agreement is not waiting for a signed copy");
        }
        FileInfo file = files.requireUsable(fileId, FilePurpose.CUSTOMER_AGREEMENT, customer.getId());
        Map<String, Object> before = agreement.auditView();
        agreement.signedCopyUploaded(file.id(), Caller.requireUserId(), Instant.now());
        audit.record("AGREEMENT_SIGNED_COPY_UPLOADED", "customer", customer.getId(), customer.getId(), before,
                agreement.auditView());
        workflow.openTask(CustomerTransitions.WORKFLOW, CustomerTransitions.ref(customer), "check-agreements",
                "Check signed agreements", Permissions.CUSTOMER_MANAGE, Duration.ofDays(2), ESCALATE);
        return views.account(customer);
    }

    // ---- Expiry (ST-03.5) ------------------------------------------------------------------------------

    @Scheduled(cron = "${factoryhub.customer.agreements.check-cron:0 30 6 * * *}", zone = "Asia/Kolkata")
    @Transactional
    public void checkExpiry() {
        int[] counts = expire(AccountRules.today());
        if (counts[0] + counts[1] > 0) {
            log.info("Agreement check: {} renewal reminders, {} expired", counts[0], counts[1]);
        }
    }

    /** Reminds about agreements running out within the notice period and expires those that ran out. */
    @Transactional
    public int[] expire(LocalDate today) {
        int reminded = 0;
        for (Agreement agreement : agreements.findVerifiedEndingBeforeNotReminded(today.plus(
                properties.renewalNotice()))) {
            Customer customer = customers.findById(agreement.getCustomerId()).orElse(null);
            if (customer == null) {
                continue;
            }
            agreement.renewalReminded(Instant.now());
            workflow.openTask(CustomerTransitions.WORKFLOW, CustomerTransitions.ref(customer),
                    renewTask(agreement.getKind()), "Renew " + agreement.getKind().title() + " (ends "
                            + LONG_DATE.format(agreement.getValidUntil()) + ")", Permissions.CUSTOMER_MANAGE,
                    Duration.ofDays(7), ESCALATE);
            String to = directory.find(customer.getRmUserId()).map(UserDirectory.Contact::email).orElse(salesInbox);
            EmailMessage message = new EmailMessage(to, "Renew the " + agreement.getKind().title() + " of "
                    + customer.getCompanyName(), """
                    The %s of %s ends on %s. Start the renewal in factoryHub so RFQs are not paused.
                    """.formatted(agreement.getKind().title(), customer.getCompanyName(),
                    LONG_DATE.format(agreement.getValidUntil())));
            AfterCommit.run(() -> notifications.send(message));
            reminded++;
        }
        int expired = 0;
        for (Agreement agreement : agreements.findVerifiedEnded(today)) {
            Map<String, Object> before = agreement.auditView();
            agreement.expired();
            audit.recordSystem("AGREEMENT_EXPIRED", "customer", agreement.getCustomerId(), agreement.getCustomerId(),
                    before, agreement.auditView());
            expired++;
        }
        return new int[] {reminded, expired};
    }

    // ---- Helpers ---------------------------------------------------------------------------------------

    private void generate(Customer customer, Agreement.Kind kind, int revision) {
        String fileName = kind.name() + " - " + customer.getCompanyName() + (revision > 1 ? " - rev " + revision : "")
                + ".pdf";
        GeneratedDocument document = templates.generate(kind.templateCode(), fields(customer),
                FilePurpose.CUSTOMER_AGREEMENT, customer.getId(), fileName);
        Agreement agreement = agreements.save(new Agreement(customer.getId(), kind, revision,
                document.templateCode(), document.templateVersion(), document.file().id()));
        audit.record("AGREEMENT_SENT", "customer", customer.getId(), customer.getId(), null, agreement.auditView());
    }

    private Map<String, String> fields(Customer customer) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("customer.legalName", customer.getLegalName() != null ? customer.getLegalName()
                : customer.getCompanyName());
        fields.put("customer.companyName", customer.getCompanyName());
        fields.put("customer.gstin", customer.getGstin());
        fields.put("customer.pan", customer.getPan());
        fields.put("customer.cin", customer.getCin());
        fields.put("customer.leadNumber", customer.getLeadNumber());
        List<CustomerAddress> all = addresses.findByCustomerIdOrderBySortOrder(customer.getId());
        fields.put("customer.registeredAddress", all.stream().filter(a -> "REGISTERED".equals(a.getKind()))
                .findFirst().or(() -> all.stream().findFirst())
                .map(a -> a.getAddressLine() + ", " + a.getCity() + ", " + a.getState() + " " + a.getPincode())
                .orElse(null));
        contacts.findByCustomerIdOrderByPrimaryDescNameAsc(customer.getId()).stream().findFirst().ifPresent(c -> {
            fields.put("signatory.name", c.getName());
            fields.put("signatory.email", c.getEmail());
        });
        fields.put("agreement.date", LONG_DATE.format(AccountRules.today()));
        fields.put("agreement.validityYears", String.valueOf(properties.validity().getYears()));
        return fields;
    }

    private Agreement agreement(UUID customerId, UUID agreementId) {
        return agreements.findById(agreementId).filter(found -> found.getCustomerId().equals(customerId))
                .orElseThrow(() -> new BusinessException("AGREEMENT_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Agreement not found"));
    }

    private static String renewTask(Agreement.Kind kind) {
        return "renew-" + kind.name().toLowerCase(Locale.ROOT);
    }

    private void tellCustomer(Customer customer, String subject, String body) {
        directory.companyEditors(customer.getId()).forEach(contact -> {
            EmailMessage message = new EmailMessage(contact.email(), subject, "Hello " + contact.displayName()
                    + ",\n\n" + body);
            AfterCommit.run(() -> notifications.send(message));
        });
    }

    record AgreementDecisionInput(boolean approve, LocalDate validFrom, LocalDate validUntil, @Size(max = 1000) String reason) {
    }

    record SignedCopyInput(@NotNull UUID fileId) {
    }
}
