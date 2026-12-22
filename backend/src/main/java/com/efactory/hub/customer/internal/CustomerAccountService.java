package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.CustomerActivated;
import com.efactory.hub.customer.internal.AccountViews.AccountView;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.WorkflowEngine;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Customer profiling and activation (EP-07, ST-08.4): the needs profile, the relationship manager and
 * technical sales engineer, the payment terms the customer chooses, and activation with the Customer ID.
 */
@Service
class CustomerAccountService {

    static final String RM_ROLE = "FACTORY_HUB_SALES";
    static final String ENGINEER_ROLE = "FACTORY_HUB_TECH_SALES";

    /** Statuses in which an account is still being set up and the customer may still change the terms. */
    private static final Set<CustomerStatus> TERMS_OPEN = EnumSet.of(CustomerStatus.KYC_VERIFIED,
            CustomerStatus.PROFILED, CustomerStatus.AGREEMENTS_PENDING);
    private static final Set<CustomerStatus> PROFILE_OPEN = EnumSet.complementOf(EnumSet.of(CustomerStatus.LEAD,
            CustomerStatus.KYC_SUBMITTED, CustomerStatus.KYC_REJECTED, CustomerStatus.BLACKLISTED));
    /** Customers that no longer count towards a staff member's load. */
    private static final Set<CustomerStatus> NOT_LOAD = EnumSet.of(CustomerStatus.BLACKLISTED);

    private final CustomerLookup lookup;
    private final CustomerRepository customers;
    private final NeedsProfileRepository profiles;
    private final CustomerTransitions transitions;
    private final AccountViews views;
    private final AuditTrail audit;
    private final UserDirectory directory;
    private final BusinessNumbers numbers;
    private final NotificationSender notifications;
    private final ApplicationEventPublisher events;
    private final WorkflowEngine workflow;
    private final JdbcTemplate jdbc;

    CustomerAccountService(CustomerLookup lookup, CustomerRepository customers, NeedsProfileRepository profiles,
            CustomerTransitions transitions, AccountViews views, AuditTrail audit, UserDirectory directory,
            BusinessNumbers numbers, NotificationSender notifications, ApplicationEventPublisher events,
            WorkflowEngine workflow, JdbcTemplate jdbc) {
        this.lookup = lookup;
        this.customers = customers;
        this.profiles = profiles;
        this.transitions = transitions;
        this.views = views;
        this.audit = audit;
        this.directory = directory;
        this.numbers = numbers;
        this.notifications = notifications;
        this.events = events;
        this.workflow = workflow;
        this.jdbc = jdbc;
    }

    // ---- Customer side ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public AccountView myAccount() {
        return views.account(lookup.own());
    }

    /** ST-07.3: the customer chooses advance or milestone payment while the account is being set up. */
    @Transactional
    public AccountView choosePaymentTerms(PaymentTerms terms) {
        Customer customer = lookup.own();
        Caller.requirePermission(Permissions.COMPANY_EDIT);
        if (!TERMS_OPEN.contains(customer.getStatus())) {
            throw new BusinessException("TERMS_LOCKED", HttpStatus.CONFLICT, customer.getPaymentTerms() == null
                    ? "Payment terms can be chosen once your KYC is verified"
                    : "Payment terms are fixed once the account is active; ask your relationship manager to change them");
        }
        Map<String, Object> before = customer.accountAuditView();
        customer.acceptPaymentTerms(terms, Caller.requireUserId(), Instant.now());
        audit.record("CUSTOMER_PAYMENT_TERMS_CHOSEN", "customer", customer.getId(), customer.getId(), before,
                customer.accountAuditView());
        return views.account(customer);
    }

    // ---- Back office -----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public AccountView account(UUID customerId) {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requireAnyPermission(Permissions.CUSTOMER_VIEW, Permissions.CUSTOMER_MANAGE, Permissions.KYC_REVIEW);
        return views.account(lookup.byId(customerId));
    }

    /** ST-07.1: saving a complete profile while KYC is verified moves the customer to Profiled. */
    @Transactional
    public AccountView saveNeedsProfile(UUID customerId, NeedsProfileInput input) {
        CustomerLookup.requireManager();
        Customer customer = lookup.byId(customerId);
        if (!PROFILE_OPEN.contains(customer.getStatus())) {
            throw new BusinessException("PROFILE_NOT_OPEN", HttpStatus.CONFLICT,
                    "The needs profile can be filled in once the KYC is verified");
        }
        if (input.processes().contains(NeedsProfile.Process.OTHER) && KycService.clean(input.otherProcess()) == null) {
            throw new BusinessException("OTHER_PROCESS_REQUIRED", HttpStatus.BAD_REQUEST,
                    "Say which other process the customer needs");
        }
        NeedsProfile existing = profiles.findByCustomerId(customerId).orElse(null);
        Map<String, Object> before = existing == null ? null : existing.auditView();
        NeedsProfile profile = existing != null ? existing : new NeedsProfile(customerId);
        profile.update(input.processes(), KycService.clean(input.otherProcess()), KycService.clean(input.materials()),
                KycService.clean(input.monthlyVolume()), KycService.clean(input.batchSize()),
                KycService.clean(input.tolerances()), KycService.clean(input.notes()));
        profiles.saveAndFlush(profile);
        audit.record("CUSTOMER_NEEDS_PROFILE_SAVED", "customer", customerId, customerId, before, profile.auditView());
        if (customer.getStatus() == CustomerStatus.KYC_VERIFIED) {
            transitions.move(customer, "save-needs-profile", null);
        }
        return views.account(customer);
    }

    /** ST-07.2: who can be relationship manager or engineer, with how many open customers each has. */
    @Transactional(readOnly = true)
    public AssignmentCandidates candidates() {
        CustomerLookup.requireManager();
        return new AssignmentCandidates(candidates(RM_ROLE), candidates(ENGINEER_ROLE));
    }

    private List<Candidate> candidates(String role) {
        return directory.activeWithAnyRole(List.of(role)).stream()
                .map(contact -> new Candidate(contact.userId(), contact.displayName(), contact.email(),
                        RM_ROLE.equals(role) ? customers.countByRmUserIdAndStatusNotIn(contact.userId(), NOT_LOAD)
                                : customers.countByEngineerUserIdAndStatusNotIn(contact.userId(), NOT_LOAD)))
                .sorted(Comparator.comparingLong(Candidate::load).thenComparing(Candidate::name))
                .toList();
    }

    @Transactional
    public AccountView assign(UUID customerId, AssignmentInput input) {
        CustomerLookup.requireManager();
        Customer customer = lookup.byId(customerId);
        requireAssignable(customer);
        if (input.rmUserId() == null && input.engineerUserId() == null) {
            throw new BusinessException("ASSIGNMENT_EMPTY", HttpStatus.BAD_REQUEST,
                    "Choose a relationship manager or an engineer");
        }
        Map<String, Object> before = customer.accountAuditView();
        if (input.rmUserId() != null) {
            requireHolder(input.rmUserId(), RM_ROLE, "relationship manager");
            assignRm(customer, input.rmUserId(), "MANUAL");
        }
        if (input.engineerUserId() != null) {
            requireHolder(input.engineerUserId(), ENGINEER_ROLE, "technical sales engineer");
            assignEngineer(customer, input.engineerUserId(), "MANUAL");
        }
        audit.record("CUSTOMER_ASSIGNED", "customer", customerId, customerId, before, customer.accountAuditView());
        return views.account(customer);
    }

    /** Assigns whoever has the fewest open customers, to each role not yet filled (D-32). */
    @Transactional
    public AccountView autoAssign(UUID customerId) {
        CustomerLookup.requireManager();
        Customer customer = lookup.byId(customerId);
        requireAssignable(customer);
        Map<String, Object> before = customer.accountAuditView();
        if (customer.getRmUserId() == null) {
            Candidate rm = candidates(RM_ROLE).stream().findFirst().orElseThrow(() -> noCandidate("relationship manager"));
            assignRm(customer, rm.userId(), "AUTO");
        }
        if (customer.getEngineerUserId() == null) {
            Candidate engineer = candidates(ENGINEER_ROLE).stream().findFirst()
                    .orElseThrow(() -> noCandidate("technical sales engineer"));
            assignEngineer(customer, engineer.userId(), "AUTO");
        }
        audit.record("CUSTOMER_ASSIGNED", "customer", customerId, customerId, before, customer.accountAuditView());
        return views.account(customer);
    }

    /** ST-08.4: issues the Customer ID, opens RFQs and welcomes the customer. */
    @Transactional
    public AccountView activate(UUID customerId) {
        CustomerLookup.requireManager();
        Customer customer = lookup.byId(customerId);
        transitions.move(customer, "activate-account", null);
        Map<String, Object> before = customer.accountAuditView();
        customer.issueCustomerNumber(numbers.next(NumberType.CUSTOMER));
        customers.saveAndFlush(customer);
        audit.record("CUSTOMER_ACTIVATED", "customer", customerId, customerId, before, customer.accountAuditView());
        workflow.closeTasks(customerId, "activate-account", "Activated");
        events.publishEvent(new CustomerActivated(customerId, customer.getCustomerNumber(), customer.getCompanyName(),
                Caller.requireUserId()));
        welcome(customer);
        return views.account(customer);
    }

    // ---- Helpers ---------------------------------------------------------------------------------------

    private void assignRm(Customer customer, UUID userId, String method) {
        customer.assignRm(userId);
        history(customer.getId(), "RM", userId, method);
    }

    private void assignEngineer(Customer customer, UUID userId, String method) {
        customer.assignEngineer(userId);
        history(customer.getId(), "ENGINEER", userId, method);
    }

    private void history(UUID customerId, String role, UUID userId, String method) {
        jdbc.update("""
                insert into customer.assignment_history (id, customer_id, role, user_id, method, assigned_at, assigned_by)
                values (?, ?, ?, ?, ?, ?, ?)""", Ids.newId(), customerId, role,
                userId, method, Timestamp.from(Instant.now()), Caller.requireUserId());
    }

    private void requireHolder(UUID userId, String role, String what) {
        boolean holds = directory.activeWithAnyRole(List.of(role)).stream().anyMatch(c -> c.userId().equals(userId));
        if (!holds) {
            throw new BusinessException("ASSIGNEE_NOT_ELIGIBLE", HttpStatus.BAD_REQUEST,
                    "That person is not an active " + what);
        }
    }

    private static void requireAssignable(Customer customer) {
        if (customer.getStatus() == CustomerStatus.BLACKLISTED) {
            throw new BusinessException("CUSTOMER_NOT_ACTIVE", HttpStatus.CONFLICT, "This customer is blacklisted");
        }
    }

    private static BusinessException noCandidate(String what) {
        return new BusinessException("NO_ASSIGNEE_AVAILABLE", HttpStatus.CONFLICT,
                "There is no active " + what + " to assign");
    }

    private void welcome(Customer customer) {
        String rm = directory.find(customer.getRmUserId())
                .map(contact -> contact.displayName() + " (" + contact.email()
                        + (contact.mobile() == null ? "" : ", " + contact.mobile()) + ")")
                .orElse("your factoryHub team");
        for (Contact contact : directory.companyEditors(customer.getId())) {
            EmailMessage message = new EmailMessage(contact.email(), "Welcome to factoryHub", """
                    Hello %s,

                    The factoryHub account of %s is active. Your Customer ID is %s.

                    You can now send enquiries (RFQs) from the portal. Your relationship manager is %s.
                    """.formatted(contact.displayName(), customer.getCompanyName(), customer.getCustomerNumber(), rm));
            AfterCommit.run(() -> notifications.send(message));
        }
    }

    // ---- Inputs and outputs ----------------------------------------------------------------------------

    record NeedsProfileInput(@NotEmpty List<NeedsProfile.Process> processes, @Size(max = 200) String otherProcess,
            @Size(max = 1000) String materials, @Size(max = 200) String monthlyVolume,
            @Size(max = 200) String batchSize, @Size(max = 500) String tolerances, @Size(max = 2000) String notes) {
    }

    record PaymentTermsInput(@NotNull PaymentTerms terms) {
    }

    record AssignmentInput(UUID rmUserId, UUID engineerUserId) {
    }

    @Schema(requiredProperties = {"userId", "name", "email", "load"})
    record Candidate(UUID userId, String name, String email, long load) {
    }

    @Schema(requiredProperties = {"relationshipManagers", "engineers"})
    record AssignmentCandidates(List<Candidate> relationshipManagers, List<Candidate> engineers) {
    }
}
