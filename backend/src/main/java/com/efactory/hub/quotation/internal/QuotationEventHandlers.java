package com.efactory.hub.quotation.internal;

import com.efactory.hub.anonymisation.ReleasedDrawings;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.PartRevised;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.VendorPart;
import com.efactory.hub.vendor.VendorOnboarding;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/** Reacts to other modules' events. */
@Component
class QuotationEventHandlers {

    private final VendorInviteRepository invites;
    private final RfqQuoting quoting;
    private final ReleasedDrawings released;
    private final VendorOnboarding onboarding;
    private final AuditTrail audit;

    QuotationEventHandlers(VendorInviteRepository invites, RfqQuoting quoting, ReleasedDrawings released,
            VendorOnboarding onboarding, AuditTrail audit) {
        this.invites = invites;
        this.quoting = quoting;
        this.released = released;
        this.onboarding = onboarding;
        this.audit = audit;
    }

    /**
     * A part was revised after vendors were invited: their drawings and quotes may be out of date until the
     * engineer releases new drawings and sends the RFQ again (ST-14.4, ST-17.2).
     */
    @EventListener
    void on(PartRevised revised) {
        String label = quoting.vendorParts(revised.rfqId()).stream()
                .filter(part -> part.partId().equals(revised.partId())).map(VendorPart::label).findFirst()
                .orElse("A part");
        String refNo = released.refNo(revised.rfqId()).orElse(null);
        for (VendorInvite invite : invites.findByRfqIdOrderByInvitedAt(revised.rfqId())) {
            if (!invite.open()) {
                continue;
            }
            Map<String, Object> before = invite.auditView();
            invite.outdated(label + " revised to revision " + revised.revision());
            invites.save(invite);
            audit.record("VENDOR_INVITE_OUTDATED", "rfq", revised.rfqId(), null, before, invite.auditView());
            if (refNo != null) {
                onboarding.tellVendor(invite.getVendorId(), "RFQ " + refNo + " is being revised", label + " of RFQ "
                        + refNo + " has changed. factoryHub will send the updated drawings; please wait for them "
                        + "before finalising your quote.");
            }
        }
    }
}
