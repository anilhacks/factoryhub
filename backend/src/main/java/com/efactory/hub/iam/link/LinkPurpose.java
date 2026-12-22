package com.efactory.hub.iam.link;

public enum LinkPurpose {
    /** Customer or vendor asked for a link on the public page (FR-CO-01, FR-VO-01). */
    SELF_REGISTRATION,
    /** Sent with an invitation from Sales or Vendor Management (FR-CO-01a, FR-VO-01a). */
    INVITATION,
    /** New factoryHub staff account created by an admin (ST-01.8). */
    STAFF_INVITATION,
    /** A customer or vendor admin added a user to their company (ST-01.4). */
    TEAM_INVITATION,
    /** Forgot password (ST-01.2). */
    PASSWORD_RESET
}
