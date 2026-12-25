package com.efactory.hub.quotation.internal;

import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.QuotingRfq;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

/** Reminds clients of quotations that expire soon (D-56). */
@Component
class CustomerQuotationJobs {

    private static final Logger log = LoggerFactory.getLogger(CustomerQuotationJobs.class);

    private final QuotationRepository quotations;
    private final QuoteSettings settings;
    private final RfqQuoting quoting;
    private final AuditTrail audit;

    CustomerQuotationJobs(QuotationRepository quotations, QuoteSettings settings, RfqQuoting quoting,
            AuditTrail audit) {
        this.quotations = quotations;
        this.settings = settings;
        this.quoting = quoting;
        this.audit = audit;
    }

    @Scheduled(cron = "${factoryhub.quotation.expiry-reminder-cron:0 30 9 * * *}", zone = "Asia/Kolkata")
    @Transactional
    public void remindExpiring() {
        LocalDate today = LocalDate.now(QuotationService.INDIA);
        int days = settings.read().expiryReminderDays();
        int sent = 0;
        for (Quotation quotation : quotations.findToRemind(today, today.plusDays(days))) {
            QuotingRfq rfq = quoting.rfq(quotation.getRfqId());
            if (!CustomerQuotationService.FOLLOWING_UP.contains(rfq.status())) {
                continue;
            }
            Map<String, Object> before = quotation.auditView();
            quotation.expiryReminded(Instant.now());
            quotations.save(quotation);
            audit.recordSystem("QUOTATION_EXPIRY_REMINDED", "quotation", quotation.getId(), quotation.getCustomerId(),
                    before, quotation.auditView());
            quoting.tellClient(rfq.id(), "Quotation " + quotation.displayNumber() + " expires on "
                            + QuotationService.LONG_DATE.format(quotation.getValidUntil()),
                    "Our quotation " + quotation.displayNumber() + " for your enquiry " + rfq.number() + " (\""
                            + rfq.title() + "\") is valid until " + QuotationService.LONG_DATE.format(
                            quotation.getValidUntil()) + ". Sign in to factoryHub and open RFQs & quotes to accept "
                            + "it or ask for a revision.");
            sent++;
        }
        if (sent > 0) {
            log.info("Reminded {} clients of quotations expiring soon", sent);
        }
    }
}
