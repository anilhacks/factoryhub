package com.efactory.hub.customer.internal;

import com.efactory.hub.customer.CustomerRegistered;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.CompanyDuplicateCheck.Finding;
import com.efactory.hub.iam.ExternalSignUp;
import com.efactory.hub.iam.LinkClaim;
import com.efactory.hub.iam.OtpChannel;
import com.efactory.hub.iam.Registration;
import com.efactory.hub.iam.SignUpResult;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.text.Normalise;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Customer sign-up from a registration link (FR-CO-01, FR-CO-01a): creates the Lead with its Lead
 * Number (ST-05.3), the primary contact and the account owner's login, then asks for the OTP.
 */
@Service
class CustomerSignUpService {

    private final Registration registration;
    private final CustomerRepository customers;
    private final CustomerContactRepository contacts;
    private final CustomerStatusHistoryRepository history;
    private final CustomerDuplicates duplicates;
    private final BusinessNumbers numbers;
    private final AuditTrail audit;
    private final ApplicationEventPublisher events;
    private final NotificationSender notifications;
    private final UserDirectory directory;
    private final String salesInbox;

    CustomerSignUpService(Registration registration, CustomerRepository customers, CustomerContactRepository contacts,
            CustomerStatusHistoryRepository history, CustomerDuplicates duplicates, BusinessNumbers numbers,
            AuditTrail audit, ApplicationEventPublisher events, NotificationSender notifications,
            UserDirectory directory, @Value("${factoryhub.inbox.sales}") String salesInbox) {
        this.registration = registration;
        this.customers = customers;
        this.contacts = contacts;
        this.history = history;
        this.duplicates = duplicates;
        this.numbers = numbers;
        this.audit = audit;
        this.events = events;
        this.notifications = notifications;
        this.directory = directory;
        this.salesInbox = salesInbox;
    }

    @Transactional
    public CustomerSignUpResult signUp(CustomerSignUp form) {
        LinkClaim claim = registration.claim(form.token(), Audience.CUSTOMER, form.password());
        String mobile = Normalise.indianMobile(form.mobile());
        String companyName = form.companyName().trim();
        Optional<Finding> finding = duplicates.find(companyName, mobile, null);
        if (finding.isPresent() && finding.get().exact()) {
            throw new BusinessException("DUPLICATE_CUSTOMER", HttpStatus.CONFLICT, finding.get().reason()
                    + ". Contact factoryHub if this is your company");
        }

        Instant now = Instant.now();
        Customer customer = new Customer(numbers.next(NumberType.LEAD_SIGNUP), companyName, form.primaryIndustry().trim(),
                form.location().trim(), claim.invited() ? CompanySource.INVITED : CompanySource.SELF_REGISTERED,
                claim.invitedBy());
        finding.ifPresent(likely -> customer.flagPossibleDuplicate(likely.reason()));
        customers.saveAndFlush(customer);
        CustomerContact contact = contacts.save(new CustomerContact(customer.getId(), form.contactName().trim(),
                claim.email(), mobile, true));
        history.save(new CustomerStatusHistory(customer.getId(), null, CustomerStatus.LEAD,
                claim.invited() ? "Registered from invitation" : "Self-registered", now, null));

        SignUpResult result = registration.signUp(claim, new ExternalSignUp(customer.getId(),
                form.contactName().trim(), mobile, form.password(), form.otpChannel()));
        contact.linkUser(result.userId());

        audit.recordAs(result.userId(), "CUSTOMER_REGISTERED", "customer", customer.getId(), customer.getId(), null,
                customer.auditView());
        events.publishEvent(new CustomerRegistered(customer.getId(), customer.getLeadNumber(), companyName,
                claim.invitedBy(), customer.isDuplicateFlag()));
        notifySales(customer, claim);
        return new CustomerSignUpResult(customer.getLeadNumber(), result);
    }

    private void notifySales(Customer customer, LinkClaim claim) {
        String to = directory.find(claim.invitedBy()).map(UserDirectory.Contact::email).orElse(salesInbox);
        String body = """
                %s has registered with factoryHub as a customer.

                Lead number: %s
                Source: %s%s
                """.formatted(customer.getCompanyName(), customer.getLeadNumber(),
                claim.invited() ? "your invitation" : "self-registration",
                customer.isDuplicateFlag() ? "\nPossible duplicate: check before qualifying." : "");
        EmailMessage message = new EmailMessage(to, "New customer lead " + customer.getLeadNumber(), body);
        AfterCommit.run(() -> notifications.send(message));
    }

    record CustomerSignUp(String token, String companyName, String contactName, String mobile, String location,
            String primaryIndustry, String password, OtpChannel otpChannel) {

        @Override
        public String toString() {
            return "CustomerSignUp[companyName=" + companyName + "]";
        }
    }

    record CustomerSignUpResult(String leadNumber, SignUpResult signUp) {
    }
}
