package com.efactory.hub.rfq.internal;

import com.efactory.hub.customer.CustomerRegistered;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Reacts to other modules' events, in the publishing transaction. */
@Component
class RfqEventHandlers {

    private final RfqService rfqs;

    RfqEventHandlers(RfqService rfqs) {
        this.rfqs = rfqs;
    }

    /** A client Sales captured an enquiry for has registered: link the enquiry to them (FR-OR-01, D-43). */
    @EventListener
    void on(CustomerRegistered registered) {
        rfqs.linkRegisteredCustomer(registered.customerId());
    }
}
