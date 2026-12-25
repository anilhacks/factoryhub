package com.efactory.hub.rfq.internal;

import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.shared.persistence.AfterCommit;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Emails about an RFQ, sent after the transaction commits. Nothing written to the client may name a vendor
 * (FR-CF-02).
 */
@Component
class RfqNotices {

    private final UserDirectory users;
    private final NotificationSender notifications;

    RfqNotices(UserDirectory users, NotificationSender notifications) {
        this.users = users;
        this.notifications = notifications;
    }

    /** The client: the contact on the enquiry and, once linked, the customer's own users. */
    void tellClient(Rfq rfq, String subject, String body) {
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
    void tellEngineering(Rfq rfq, String subject, String body) {
        List<UUID> people = new ArrayList<>();
        people.add(rfq.getEngineerUserId());
        people.add(rfq.getSalesOwnerId());
        people.stream().filter(Objects::nonNull).distinct()
                .forEach(id -> users.find(id).ifPresent(person -> email(person.email(), subject, body)));
    }

    void email(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            return;
        }
        AfterCommit.run(() -> notifications.send(new EmailMessage(to, subject, body)));
    }

    static String number(Rfq rfq) {
        return rfq.getLeadNumber() == null ? "your RFQ" : rfq.getLeadNumber();
    }
}
