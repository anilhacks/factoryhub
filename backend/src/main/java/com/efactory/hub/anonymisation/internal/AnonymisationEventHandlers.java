package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.rfq.RfqSubmitted;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Reacts to other modules' events. */
@Component
class AnonymisationEventHandlers {

    private final RefNumbers refs;

    AnonymisationEventHandlers(RefNumbers refs) {
        this.refs = refs;
    }

    /** An RFQ entered back office review: give it its Ref No. (ST-15.1, D-42). */
    @EventListener
    void on(RfqSubmitted submitted) {
        refs.ensure(submitted.rfqId());
    }
}
