package com.efactory.hub.iam;

/**
 * Permission names used in {@code roles.yml}. A signed-in user gets the authority
 * {@code PERM_<permission>} for every permission of every role they hold.
 */
public final class Permissions {

    public static final String AUTHORITY_PREFIX = "PERM_";

    /** Create factoryHub staff users and assign FACTORY_HUB_* roles (ST-01.8). */
    public static final String STAFF_USER_MANAGE = "staff-user:manage";
    /** Assign back office tasks to staff and keep the auto-assignment rules (D-73). */
    public static final String TASK_ASSIGN = "task:assign";
    /** Invite customers and see customer invitations (ST-01.7). */
    public static final String INVITATION_CUSTOMER = "invitation:customer";
    /** Invite vendors and see vendor invitations (ST-01.7). */
    public static final String INVITATION_VENDOR = "invitation:vendor";

    /** Invite and manage users of the caller's own company (ST-01.4). */
    public static final String TEAM_MANAGE = "team:manage";
    /** Edit the caller's own company KYC or vendor application and upload its documents (ST-06.3, ST-09.6). */
    public static final String COMPANY_EDIT = "company:edit";
    /** See customers and their KYC. */
    public static final String CUSTOMER_VIEW = "customer:view";
    /** Check and decide customer KYC (ST-06.4, ST-06.5). */
    public static final String KYC_REVIEW = "kyc:review";
    /** See vendors and their applications. */
    public static final String VENDOR_VIEW = "vendor:view";
    /** Desk-screen vendor applications (ST-09.4, ST-09.5). */
    public static final String VENDOR_SCREEN = "vendor:screen";
    /** Maintain checklists, skill tags and tiers (D-24, D-26). */
    public static final String MASTERS_MANAGE = "masters:manage";
    /** Needs profile, RM and engineer assignment, agreements and activation of customers (EP-07, EP-08). */
    public static final String CUSTOMER_MANAGE = "customer:manage";
    /** Edit document templates (ST-03.4). */
    public static final String TEMPLATE_MANAGE = "template:manage";
    /** Carry out site and technical audits and record their evidence (EP-10, EP-11, D-34). */
    public static final String VENDOR_AUDIT = "vendor:audit";
    /** Schedule audits and decide pre-qualification, technical approval, commercials, agreements and activation (D-34). */
    public static final String VENDOR_MANAGE = "vendor:manage";
    /** See vendor rate cards and benchmarks (ST-12.1, D-34). */
    public static final String VENDOR_RATES = "vendor:rates";
    /** Customer users: raise and revise their company's RFQs (FR-CO-10). */
    public static final String RFQ_RAISE = "rfq:raise";
    /** Staff: see enquiries and RFQs with their original drawings. */
    public static final String RFQ_VIEW = "rfq:view";
    /** Staff: capture enquiries, verify client details, link the customer, archive (FR-OR-01, FR-OR-02). */
    public static final String RFQ_INTAKE = "rfq:intake";
    /** Staff: review RFQs, revise parts, anonymise drawings and check releases (FR-OR-04, FR-CF-03). */
    public static final String RFQ_ENGINEER = "rfq:engineer";
    /** Staff: assign RFQs to engineers (FR-OR-03). */
    public static final String RFQ_ASSIGN = "rfq:assign";
    public static final String RFQ_COMPARE = "rfq:compare";
    public static final String RFQ_QUOTE = "rfq:quote";
    public static final String QUOTE_PREPARE = "quote:prepare";
    public static final String QUOTE_APPROVE = "quote:approve";
    public static final String ORDER_VIEW = "order:view";
    public static final String ORDER_CONFIRM = "order:confirm";
    public static final String ORDER_OPERATE = "order:operate";
    public static final String PO_RESPOND = "po:respond";
    /** Write QAPs, schedule and record inspections, decide NCRs, verify QC documents (EP-22). */
    public static final String QUALITY_MANAGE = "quality:manage";
    /** Approve or return the own company's QAPs and QC packs, decide concessions (EP-22). */
    public static final String QUALITY_APPROVE = "quality:approve";
    /** See receipts in detail, vendor payables, order costs and margins (EP-23). */
    public static final String FINANCE_VIEW = "finance:view";
    /** Record receipts and costs, release orders for dispatch, record and pay vendor invoices (EP-23, D-68). */
    public static final String FINANCE_MANAGE = "finance:manage";
    /** Book shipments, record tracking and proof of delivery (EP-24, D-70). */
    public static final String LOGISTICS_MANAGE = "logistics:manage";
    /** Give the own company's dispatch clearance for an order (ST-24.1). */
    public static final String DISPATCH_CLEAR = "dispatch:clear";

    private Permissions() {
    }

    public static String authority(String permission) {
        return AUTHORITY_PREFIX + permission;
    }
}
