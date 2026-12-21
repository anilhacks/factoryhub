package com.efactory.hub.iam;

/** Which kind of user a role belongs to. A customer or vendor user only ever holds roles of its own audience. */
public enum Audience {
    /** factoryHub staff using the back office. */
    FACTORY_HUB,
    /** Users of a customer company. */
    CUSTOMER,
    /** Users of a vendor company. */
    VENDOR,
    /** External partners with a limited login (TPIA inspectors, logistics partners). */
    EXTERNAL
}
