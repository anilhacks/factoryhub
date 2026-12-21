package com.efactory.hub.iam;

/**
 * Permission names used in {@code roles.yml}. A signed-in user gets the authority
 * {@code PERM_<permission>} for every permission of every role they hold.
 */
public final class Permissions {

    public static final String AUTHORITY_PREFIX = "PERM_";

    /** Create factoryHub staff users and assign FACTORY_HUB_* roles (ST-01.8). */
    public static final String STAFF_USER_MANAGE = "staff-user:manage";
    /** Invite customers and see customer invitations (ST-01.7). */
    public static final String INVITATION_CUSTOMER = "invitation:customer";
    /** Invite vendors and see vendor invitations (ST-01.7). */
    public static final String INVITATION_VENDOR = "invitation:vendor";

    private Permissions() {
    }

    public static String authority(String permission) {
        return AUTHORITY_PREFIX + permission;
    }
}
