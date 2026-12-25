package com.efactory.hub.rfq.internal;

import java.util.EnumSet;
import java.util.Set;

/** Enquiry statuses (requirements 6.1), as in the {@code enquiry} workflow of workflows.yml. */
enum RfqStatus {
    DRAFT, LEAD_CREATED, DETAILS_INCOMPLETE, IN_REVIEW, QUERIES_OPEN, SENT_TO_VENDORS, NOT_QUOTED, QUOTED,
    FOLLOW_UP, WON, LOST, ARCHIVED;

    /** Before engineering: details and revision 1 of each part are edited in place. */
    static final Set<RfqStatus> INTAKE = EnumSet.of(DRAFT, LEAD_CREATED, DETAILS_INCOMPLETE);

    /** In engineering and quoting: every change to a part is a new revision (ST-14.4). */
    static final Set<RfqStatus> ENGINEERING = EnumSet.of(IN_REVIEW, QUERIES_OPEN, SENT_TO_VENDORS, QUOTED,
            FOLLOW_UP);

    /** Parts may be reviewed and queries raised (ST-16.1, ST-16.2). */
    static final Set<RfqStatus> REVIEWABLE = EnumSet.of(IN_REVIEW, QUERIES_OPEN, SENT_TO_VENDORS);

    /** Engineering workload that counts when assigning an engineer (ST-14.5). */
    static final Set<RfqStatus> REVIEW_LOAD = EnumSet.of(IN_REVIEW, QUERIES_OPEN);
}
