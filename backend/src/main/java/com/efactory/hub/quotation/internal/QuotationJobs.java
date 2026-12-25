package com.efactory.hub.quotation.internal;

import com.efactory.hub.anonymisation.ReleasedDrawings;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.vendor.VendorOnboarding;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/** Reminds vendors that have not quoted, the set time before the due date (ST-17.2, D-48). */
@Component
class QuotationJobs {

    private static final Logger log = LoggerFactory.getLogger(QuotationJobs.class);
    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.ENGLISH);

    private final VendorInviteRepository invites;
    private final RfqQuoting quoting;
    private final ReleasedDrawings released;
    private final VendorOnboarding onboarding;
    private final AuditTrail audit;
    private final QuotationProperties properties;

    QuotationJobs(VendorInviteRepository invites, RfqQuoting quoting, ReleasedDrawings released,
            VendorOnboarding onboarding, AuditTrail audit, QuotationProperties properties) {
        this.invites = invites;
        this.quoting = quoting;
        this.released = released;
        this.onboarding = onboarding;
        this.audit = audit;
        this.properties = properties;
    }

    @Scheduled(cron = "${factoryhub.quotation.reminder-cron:0 15 * * * *}", zone = "Asia/Kolkata")
    @Transactional
    public void remind() {
        Instant now = Instant.now();
        int sent = 0;
        for (VendorInvite invite : invites.findToRemind(now, now.plus(properties.reminderBefore()))) {
            if (!"SENT_TO_VENDORS".equals(quoting.status(invite.getRfqId()))) {
                continue;
            }
            String refNo = released.refNo(invite.getRfqId()).orElse(null);
            if (refNo == null) {
                continue;
            }
            Map<String, Object> before = invite.auditView();
            invite.reminded(now);
            invites.save(invite);
            audit.recordSystem("VENDOR_RFQ_REMINDED", "vendor_invite", invite.getId(), invite.getVendorId(), before,
                    invite.auditView());
            onboarding.tellVendor(invite.getVendorId(), "Reminder: quote for RFQ " + refNo + " is due soon",
                    "Your quote for RFQ " + refNo + " is due by " + DUE.format(invite.getDueAt()
                            .atZone(QuotationService.INDIA)) + " IST. Sign in to factoryHub and open RFQs to quote, "
                            + "or decline if you cannot.");
            sent++;
        }
        if (sent > 0) {
            log.info("Reminded {} vendors of quotes due soon", sent);
        }
    }
}
