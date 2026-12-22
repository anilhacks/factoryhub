package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.CustomerKycApproved;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.text.NameMatch;
import com.efactory.hub.shared.verification.TaxIdVerifier;
import com.efactory.hub.shared.verification.TaxIdVerifier.TaxIdResult;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import com.efactory.hub.customer.internal.KycViews.AddressInput;
import com.efactory.hub.customer.internal.KycViews.CustomerDetail;
import com.efactory.hub.customer.internal.KycViews.CustomerSummary;
import com.efactory.hub.customer.internal.KycViews.KycProfileInput;
import com.efactory.hub.customer.internal.KycViews.KycView;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Customer KYC (ST-06.3 to ST-06.5). The customer fills in company details and uploads a document for
 * each checklist item, then submits; GSTIN and PAN are checked and a review task opens. The reviewer
 * approves or rejects each document with a reason, then verifies the KYC or returns it for correction,
 * in which case the customer replaces only the rejected documents.
 */
@Service
class KycService {

    static final String WORKFLOW = "customer-onboarding";
    private static final Set<CustomerStatus> EDITABLE = EnumSet.of(CustomerStatus.LEAD, CustomerStatus.KYC_REJECTED);

    private final CustomerRepository customers;
    private final CustomerAddressRepository addresses;
    private final CustomerContactRepository contacts;
    private final CustomerStatusHistoryRepository history;
    private final KycRequirementRepository requirements;
    private final KycDocumentRepository documents;
    private final KycRules rules;
    private final KycViews views;
    private final Files files;
    private final TaxIdVerifier taxIds;
    private final WorkflowEngine workflow;
    private final AuditTrail audit;
    private final UserDirectory directory;
    private final NotificationSender notifications;
    private final ApplicationEventPublisher events;

    KycService(CustomerRepository customers, CustomerAddressRepository addresses,
            CustomerContactRepository contacts, CustomerStatusHistoryRepository history,
            KycRequirementRepository requirements, KycDocumentRepository documents, KycRules rules, KycViews views,
            Files files, TaxIdVerifier taxIds, WorkflowEngine workflow, AuditTrail audit, UserDirectory directory,
            NotificationSender notifications, ApplicationEventPublisher events) {
        this.customers = customers;
        this.addresses = addresses;
        this.contacts = contacts;
        this.history = history;
        this.requirements = requirements;
        this.documents = documents;
        this.rules = rules;
        this.views = views;
        this.files = files;
        this.taxIds = taxIds;
        this.workflow = workflow;
        this.audit = audit;
        this.directory = directory;
        this.notifications = notifications;
        this.events = events;
    }

    // ---- The customer's own KYC ----------------------------------------------------------------------

    @Transactional(readOnly = true)
    public KycView myKyc() {
        return views.kyc(ownCustomer());
    }

    @Transactional
    public KycView saveProfile(KycProfileInput input) {
        Customer customer = ownCustomer();
        requireEditable(customer);
        Map<String, Object> before = customer.kycAuditView();
        customer.updateKycProfile(clean(input.legalName()), upper(input.gstin()), upper(input.pan()),
                upper(input.cin()), clean(input.bankAccountName()), digits(input.bankAccountNumber()),
                upper(input.bankIfsc()), clean(input.bankName()));
        List<AddressInput> newAddresses = input.addresses() == null ? List.of() : input.addresses();
        String beforeAddresses = addressSummary(customer.getId());
        addresses.deleteByCustomerId(customer.getId());
        addresses.flush();
        int order = 0;
        for (AddressInput address : newAddresses) {
            addresses.save(new CustomerAddress(customer.getId(), address.kind().name(), address.addressLine().trim(),
                    address.city().trim(), address.state().trim(), address.pincode().trim(), order++));
        }
        addresses.flush();
        Map<String, Object> after = customer.kycAuditView();
        before.put("addresses", beforeAddresses);
        after.put("addresses", addressSummary(customer.getId()));
        audit.record("KYC_PROFILE_SAVED", "customer", customer.getId(), customer.getId(), before, after);
        return views.kyc(customer);
    }

    @Transactional
    public KycView attachDocument(String requirementCode, UUID fileId) {
        Customer customer = ownCustomer();
        requireEditable(customer);
        KycRequirement requirement = requirements.findByCode(requirementCode).filter(KycRequirement::isActive)
                .orElseThrow(() -> new BusinessException("KYC_ITEM_UNKNOWN", HttpStatus.NOT_FOUND,
                        "No such checklist item"));
        KycDocument document = documents.findByCustomerIdAndRequirementCode(customer.getId(), requirement.getCode())
                .orElse(null);
        if (document != null && customer.getStatus() == CustomerStatus.KYC_REJECTED
                && KycDocument.APPROVED.equals(document.getStatus())) {
            throw new BusinessException("KYC_DOCUMENT_APPROVED", HttpStatus.CONFLICT,
                    "This document was approved; only rejected documents can be replaced");
        }
        FileInfo file = files.requireUsable(fileId, FilePurpose.CUSTOMER_KYC, customer.getId());
        Map<String, Object> before = document == null ? null : document.auditView();
        if (document == null) {
            document = new KycDocument(customer.getId(), requirement.getCode());
        }
        document.replaceFile(file, Caller.requireUserId(), Instant.now());
        documents.save(document);
        audit.record("KYC_DOCUMENT_UPLOADED", "customer", customer.getId(), customer.getId(), before,
                document.auditView());
        return views.kyc(customer);
    }

    @Transactional
    public KycView submit() {
        Customer customer = ownCustomer();
        move(customer, "submit-kyc", null);
        checkTaxIds(customer);
        return views.kyc(customer);
    }

    // ---- Back office -----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<CustomerSummary> list(CustomerStatus status) {
        requireStaffView();
        List<Customer> found = status == null ? customers.findAllByOrderByCreatedAtDesc()
                : customers.findByStatusOrderByCreatedAtDesc(status);
        return found.stream().map(views::summary).toList();
    }

    @Transactional(readOnly = true)
    public CustomerDetail detail(UUID customerId) {
        requireStaffView();
        return views.detail(customer(customerId));
    }

    /** Runs the GSTIN and PAN checks again, for example after the provider was unavailable. */
    @Transactional
    public CustomerDetail recheckTaxIds(UUID customerId) {
        requireReviewer();
        Customer customer = customer(customerId);
        if (customer.getStatus() != CustomerStatus.KYC_SUBMITTED) {
            throw new BusinessException("KYC_NOT_UNDER_REVIEW", HttpStatus.CONFLICT, "This KYC is not under review");
        }
        checkTaxIds(customer);
        return views.detail(customer);
    }

    @Transactional
    public CustomerDetail decideDocument(UUID customerId, UUID documentId, boolean approve, String reason) {
        requireReviewer();
        Customer customer = customer(customerId);
        if (customer.getStatus() != CustomerStatus.KYC_SUBMITTED) {
            throw new BusinessException("KYC_NOT_UNDER_REVIEW", HttpStatus.CONFLICT, "This KYC is not under review");
        }
        KycDocument document = documents.findById(documentId).filter(found -> found.getCustomerId().equals(customerId))
                .orElseThrow(() -> new BusinessException("KYC_DOCUMENT_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "Document not found"));
        String cleanReason = clean(reason);
        if (!approve && cleanReason == null) {
            throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Say what is wrong so the customer can correct it");
        }
        Map<String, Object> before = document.auditView();
        document.decide(approve, cleanReason, Caller.requireUserId(), Instant.now());
        audit.record(approve ? "KYC_DOCUMENT_APPROVED" : "KYC_DOCUMENT_REJECTED", "customer", customerId,
                customerId, before, document.auditView());
        return views.detail(customer);
    }

    /** Verifies the KYC, or returns it to the customer with the rejected documents and the note. */
    @Transactional
    public CustomerDetail completeReview(UUID customerId, boolean verify, String note) {
        requireReviewer();
        Customer customer = customer(customerId);
        if (verify) {
            move(customer, "verify-kyc", clean(note));
            events.publishEvent(new CustomerKycApproved(customer.getId(), customer.getLeadNumber(),
                    Caller.requireUserId()));
            tellCustomer(customer, "Your KYC is verified", """
                    Thank you. factoryHub has verified the KYC documents of %s.

                    Your relationship manager will be in touch about the next steps.
                    """.formatted(customer.getCompanyName()));
        } else {
            String reason = rejectionReason(customer.getId(), clean(note));
            move(customer, "reject-kyc", reason);
            customer.kycRejected(reason);
            tellCustomer(customer, "Your KYC needs correction", """
                    factoryHub has checked the KYC documents of %s. Please correct the following and submit again:

                    %s

                    Sign in to factoryHub to upload corrected documents.
                    """.formatted(customer.getCompanyName(), reason));
        }
        return views.detail(customer);
    }

    // ---- Helpers -------------------------------------------------------------------------------------

    private void move(Customer customer, String action, String reason) {
        CustomerStatus from = customer.getStatus();
        CustomerStatus to = CustomerStatus.valueOf(workflow.perform(WORKFLOW, action, ref(customer), from.name(),
                reason));
        Instant now = Instant.now();
        Map<String, Object> before = customer.kycAuditView();
        customer.moveTo(to, now);
        history.save(new CustomerStatusHistory(customer.getId(), from, to, reason, now, Caller.requireUserId()));
        audit.record("CUSTOMER_STATUS_CHANGED", "customer", customer.getId(), customer.getId(), before,
                customer.kycAuditView());
    }

    static RecordRef ref(Customer customer) {
        return new RecordRef(customer.getId(), customer.getId(), customer.getLeadNumber() + " · "
                + customer.getCompanyName(), "/backoffice/customers/" + customer.getId());
    }

    /** GSTIN and PAN lookups (FR-CO-03) and how well the names agree with the legal name entered. */
    private void checkTaxIds(Customer customer) {
        TaxIdResult gstin = taxIds.verifyGstin(customer.getGstin());
        TaxIdResult pan = taxIds.verifyPan(customer.getPan());
        int score = Stream.of(gstin.legalName(), pan.legalName())
                .map(name -> NameMatch.score(customer.getLegalName(), name))
                .min(Integer::compare).orElse(0);
        Map<String, Object> before = customer.kycAuditView();
        customer.recordTaxIdCheck(gstin.status().name(), gstin.legalName(), pan.status().name(), pan.legalName(),
                score, Instant.now());
        audit.record("KYC_TAX_IDS_CHECKED", "customer", customer.getId(), customer.getId(), before,
                customer.kycAuditView());
    }

    private String rejectionReason(UUID customerId, String note) {
        Map<String, String> names = requirements.findAllByOrderBySortOrderAscNameAsc().stream()
                .collect(Collectors.toMap(KycRequirement::getCode, KycRequirement::getName));
        List<String> lines = new ArrayList<>();
        rules.rejected(customerId).forEach(document -> lines.add("- "
                + names.getOrDefault(document.getRequirementCode(), document.getRequirementCode()) + ": "
                + document.getReason()));
        if (note != null) {
            lines.add("- " + note);
        }
        return lines.isEmpty() ? null : String.join("\n", lines);
    }

    private void tellCustomer(Customer customer, String subject, String body) {
        directory.companyEditors(customer.getId()).forEach(contact -> {
            EmailMessage message = new EmailMessage(contact.email(), subject, "Hello " + contact.displayName()
                    + ",\n\n" + body);
            AfterCommit.run(() -> notifications.send(message));
        });
    }

    private String addressSummary(UUID customerId) {
        return addresses.findByCustomerIdOrderBySortOrder(customerId).stream()
                .map(address -> address.getKind() + ": " + address.getAddressLine() + ", " + address.getCity() + ", "
                        + address.getState() + " " + address.getPincode())
                .collect(Collectors.joining(" | "));
    }

    private Customer ownCustomer() {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        return customers.findById(tenant).orElseThrow(Caller::forbidden);
    }

    private Customer customer(UUID customerId) {
        return customers.findById(customerId).orElseThrow(() -> new BusinessException("CUSTOMER_NOT_FOUND",
                HttpStatus.NOT_FOUND, "Customer not found"));
    }

    private static void requireEditable(Customer customer) {
        Caller.requirePermission(Permissions.COMPANY_EDIT);
        if (!EDITABLE.contains(customer.getStatus())) {
            throw new BusinessException("KYC_LOCKED", HttpStatus.CONFLICT,
                    "Your KYC has been submitted and cannot be changed now");
        }
    }

    private static void requireStaffView() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requireAnyPermission(Permissions.CUSTOMER_VIEW, Permissions.KYC_REVIEW);
    }

    private static void requireReviewer() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.KYC_REVIEW);
    }

    static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String upper(String value) {
        String clean = clean(value);
        return clean == null ? null : clean.toUpperCase(Locale.ROOT).replace(" ", "");
    }

    private static String digits(String value) {
        String clean = clean(value);
        return clean == null ? null : clean.replace(" ", "");
    }
}
