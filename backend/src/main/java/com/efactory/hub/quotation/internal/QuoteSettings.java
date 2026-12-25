package com.efactory.hub.quotation.internal;

import com.efactory.hub.iam.Caller;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Quotation settings admins maintain (quote.setting, D-53 to D-56). */
@Component
class QuoteSettings {

    private final JdbcTemplate jdbc;

    QuoteSettings(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param defaultMarginPercent       margin a new line starts with, as a share of the price before GST
     * @param approvalBelowMarginPercent a line margin below this needs an approver
     * @param validityDays               how long a quotation stays valid by default
     * @param gstPercent                 GST a new line, and packing and freight, start with
     * @param expiryReminderDays         how many days before expiry the client is reminded
     */
    record Values(BigDecimal defaultMarginPercent, BigDecimal approvalBelowMarginPercent, int validityDays,
            BigDecimal gstPercent, int expiryReminderDays, String paymentTerms, String deliveryTerms) {

        Map<String, Object> auditView() {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("defaultMarginPercent", defaultMarginPercent);
            view.put("approvalBelowMarginPercent", approvalBelowMarginPercent);
            view.put("validityDays", validityDays);
            view.put("gstPercent", gstPercent);
            view.put("expiryReminderDays", expiryReminderDays);
            view.put("paymentTerms", paymentTerms);
            view.put("deliveryTerms", deliveryTerms);
            return view;
        }
    }

    Values read() {
        Map<String, String> rows = new HashMap<>();
        jdbc.query("select code, value from quote.setting", row -> {
            rows.put(row.getString(1), row.getString(2));
        });
        return new Values(new BigDecimal(rows.getOrDefault("DEFAULT_MARGIN_PERCENT", "15")),
                new BigDecimal(rows.getOrDefault("APPROVAL_BELOW_MARGIN_PERCENT", "10")),
                Integer.parseInt(rows.getOrDefault("VALIDITY_DAYS", "30")),
                new BigDecimal(rows.getOrDefault("GST_PERCENT", "18")),
                Integer.parseInt(rows.getOrDefault("EXPIRY_REMINDER_DAYS", "3")),
                rows.getOrDefault("PAYMENT_TERMS", ""), rows.getOrDefault("DELIVERY_TERMS", ""));
    }

    void write(Values values) {
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("DEFAULT_MARGIN_PERCENT", values.defaultMarginPercent().stripTrailingZeros().toPlainString());
        rows.put("APPROVAL_BELOW_MARGIN_PERCENT",
                values.approvalBelowMarginPercent().stripTrailingZeros().toPlainString());
        rows.put("VALIDITY_DAYS", Integer.toString(values.validityDays()));
        rows.put("GST_PERCENT", values.gstPercent().stripTrailingZeros().toPlainString());
        rows.put("EXPIRY_REMINDER_DAYS", Integer.toString(values.expiryReminderDays()));
        rows.put("PAYMENT_TERMS", values.paymentTerms());
        rows.put("DELIVERY_TERMS", values.deliveryTerms());
        Timestamp now = Timestamp.from(Instant.now());
        rows.forEach((code, value) -> jdbc.update("""
                        insert into quote.setting (code, value, updated_at, updated_by) values (?, ?, ?, ?)
                        on conflict (code) do update set value = excluded.value, updated_at = excluded.updated_at,
                        updated_by = excluded.updated_by""",
                code, value, now, Caller.userId().orElse(null)));
    }
}
