# eFactory manufacturing platform requirements

Dec 20, 2026 · @Anil

## 1. Introduction

eFactory Global Pvt. Ltd. needs one web platform that runs three linked processes: customer onboarding (18 steps), vendor onboarding and validation (18 steps), and the order lifecycle from enquiry to delivery (24 steps). This document turns the three approved process flowcharts into functional and non-functional requirements for building that platform.

### 1.1 Business model in one paragraph

eFactory is a managed manufacturing marketplace. Customers send drawings and requirements; eFactory engineers review them, strip the customer’s identity, and send them to vetted machining vendors for quotes. eFactory quotes the customer, owns the order, inspects parts at the eFactory Hub, and delivers. eFactory holds full responsibility and accountability for delivered jobs.

### 1.2 Scope

In scope:

- Customer portal: registration, KYC, RFQ upload, quotes, orders, tracking, feedback
- Vendor portal: registration, audit status, anonymous RFQs, quoting, production updates, QC reports
- Internal back office: Sales, Back Office Engineering, Vendor Management, Operations (Post-Sales), Quality, Logistics, Finance, Admin
- Workflow engine, document management, notifications, ID generation, reports
- Integration with an ERP/CRM, GSTIN/PAN verification, logistics partner, payments and e-signature

Out of scope for this release: vendor machine-level IoT data, customer self-service pricing, and a native mobile app (the web app must be responsive).

### 1.3 Source documents

| Flowchart | Steps | Phases |
| --- | --- | --- |
| Customer Onboarding Process Flow | 18 | Registration, KYC and account setup (1–9); RFQ, engineering consultation and first order (10–18) |
| End-to-End Manufacturing Process Flow | 24 | Pre-order to order confirmation (1–11); post-sales operations (12–24) |
| Vendor Onboarding and Validation Process Flow | 18 | Application, documentation and location validation (1–8); technical audit, compliance and portal activation (9–18) |

### 1.4 Definitions

| Term | Meaning |
| --- | --- |
| RFQ | Request for Quotation: drawings, models, BOM, tolerances and quantity sent for pricing |
| eFactory Ref No. | Anonymous reference that replaces the customer’s name on drawings sent to vendors |
| eFactory Hub | eFactory’s pick-up point where hold-point inspections and consolidated deliveries happen |
| Hold point | A production stage where work stops until inspection passes |
| TPIA | Third Party Inspection Agency |
| QAP | Quality Assurance Plan, with critical-to-quality (CTQ) parameters and inspection criteria |
| DFM | Design for Manufacturability review |
| FAI | First Article Inspection report |
| CAPA | Corrective and Preventive Action |
| RM | Relationship Manager assigned to a customer |
| MSA / SLA | Master Service Agreement (customer) / Service Level Agreement (vendor) |

## 2. Users, roles and permissions

The platform has two external portals and one internal back office; access is role-based, and vendors and customers must never see each other’s identity.

eFactory manages its own users: there is no external identity provider. Roles are a fixed catalogue defined in versioned configuration, not created or edited in the app; what each role may do is set in the same configuration. Admins only assign catalogue roles to users. The codes marked *proposed* below extend the six roles eFactory has named and need confirmation (section 11.3).

| Role code | Role | Portal | Main responsibilities | Key permissions |
| --- | --- | --- | --- | --- |
| `CUSTOMER_SUPER_ADMIN` | Customer account owner | Customer | Registers the company (the registering user gets this role), uploads KYC, signs NDA/MSA, approves quotes, issues POs, gives dispatch clearance and feedback | Everything in own company; add and remove customer admins and users, including other super admins |
| `CUSTOMER_ADMIN` | Customer admin | Customer | Raises RFQs, answers queries, approves quotes, issues POs, clears dispatch | Own company RFQs, quotes, orders, invoices; add and remove `CUSTOMER_USER`s |
| `CUSTOMER_USER` *(proposed)* | Customer sub-user | Customer | Raises RFQs and tracks orders | Own company RFQs and orders; no approvals, payments or user management |
| `VENDOR_SUPER_ADMIN` | Vendor account owner | Vendor | Registers the vendor (the registering user gets this role), completes audits, signs NDA/SLA/QAP, agrees commercials | Own vendor profile, bank details, payments; add and remove vendor admins and users, including other super admins |
| `VENDOR_ADMIN` | Vendor admin | Vendor | Quotes on anonymous RFQs, accepts vendor POs, updates production, uploads QC reports | Assigned RFQs by eFactory Ref No. only, own orders and payments; add and remove `VENDOR_USER`s |
| `VENDOR_USER` *(proposed)* | Vendor operator | Vendor | Stage updates and QC report uploads on assigned vendor POs | Assigned vendor POs only; no quotes, rates or payments |
| `FACTORY_HUB_SUPER_ADMIN` | System Admin | Back office | Masters, templates, workflow settings, all back office users | Full configuration; assign any role, including admins |
| `FACTORY_HUB_ADMIN` | Back office admin | Back office | Day-to-day user administration, masters and templates | Create back office users and assign any role except `FACTORY_HUB_SUPER_ADMIN` and `FACTORY_HUB_ADMIN`; no workflow settings |
| `FACTORY_HUB_SALES` *(proposed)* | Sales / Relationship Manager | Back office | Lead intake, customer invitations, client verification, query coordination, quotes, follow-ups | Customer and lead records; send customer invitations; quotes; no vendor rates |
| `FACTORY_HUB_TECH_SALES` *(proposed)* | Technical Sales Engineer | Back office | Engineering touchpoint for the customer, query resolution | RFQs, drawings, DFM notes |
| `FACTORY_HUB_ENGINEER` *(proposed)* | Back Office Engineer (drawing reading / machining expert) | Back office | Feasibility, DFM, anonymisation, vendor shortlisting | Drawings, anonymisation tools, vendor capability data |
| `FACTORY_HUB_VENDOR_MANAGER` *(proposed)* | Vendor Management | Back office | Vendor invitations, vendor screening, site visits, audits, rate negotiation, vendor agreements | Vendor records, send vendor invitations, audit forms, rates, scorecards |
| `FACTORY_HUB_AUDITOR` *(proposed)* | Auditor (field) | Back office (mobile web) | On-site address, infrastructure, machine and QMS audit | Assigned audits; GPS and photo capture |
| `FACTORY_HUB_OPERATIONS` *(proposed)* | Operations (Post-Sales) | Back office | Accepts orders from Sales, triggers vendors, tracks production, dispatch | Orders, vendor POs, production tracking |
| `FACTORY_HUB_QUALITY` *(proposed)* | Quality inspector | Back office | Hold-point inspections, QC document verification | Inspection records for assigned jobs |
| `FACTORY_HUB_LOGISTICS` *(proposed)* | Logistics coordinator | Back office | Pick-up, transit, delivery, ETA | Shipments; no pricing |
| `FACTORY_HUB_FINANCE` *(proposed)* | Finance | Back office | Credit approval, customer receipts, vendor payment scheduling | Invoices, payments, credit limits, vendor rates |
| `FACTORY_HUB_MANAGEMENT` *(proposed)* | Management | Back office | Dashboards, approvals above thresholds | Read all; approve exceptions |
| `TPIA_INSPECTOR` *(proposed)* | Third-party inspector | External login | Hold-point inspections for assigned jobs | Inspection records for assigned jobs only; no customer or vendor identity beyond the job |
| `LOGISTICS_PARTNER` *(proposed)* | Logistic partner | External login | Pick-up, transit, delivery, proof of delivery | Shipments assigned to them; no pricing |

**FR-RBAC-01** Roles come from the fixed catalogue above, defined in versioned configuration together with each role’s permissions per resource, action and field (for example, hide customer name from vendors and vendor rates from Sales). Changing the catalogue or a role’s permissions is a reviewed configuration change released through the deployment pipeline, not an in-app edit. A back office user may hold several `FACTORY_HUB_*` roles; a customer or vendor user holds exactly one role of their own company type. Every customer and vendor keeps at least one super admin. Role assignments are audit-logged.

**FR-RBAC-02** Every user action on customer, vendor, drawing, quote, order and payment records must be written to an audit log with user, time, old and new value.

## 3. System overview

The platform has three modules on one shared core: customer onboarding and vendor onboarding feed a central order flow, and only eFactory’s back office sees both sides.

*Diagram: Customers and vendors connect only through the eFactory order flow (System overview · two onboarding flows feed one order flow)*

Customer and vendor onboarding run independently; an order needs an active customer and at least one active vendor. The anonymisation step (highlighted) is where customer identity is removed before anything reaches a vendor. A customer’s and a vendor’s first completed order upgrades both to their final status.

| Module | Main users | Covers |
| --- | --- | --- |
| Customer portal | Customers | Sign-up, KYC, agreements, RFQ upload, quote approval, PO, QAP approval, tracking, dispatch clearance, feedback |
| Vendor portal | Vendors | Registration, audit status, anonymised RFQs, quotes, vendor POs, production updates, QC reports, payments |
| Back office | eFactory teams | Verification, engineering review, anonymisation, vendor selection, quotation, operations, inspection, logistics, finance |
| Field audit app (mobile web) | Auditors, inspectors | Site and machine audits with GPS and photos; hold-point inspection records |
| Shared core | All | Workflow engine, documents, notifications, IDs, audit log, reports, integrations |

## 4. Customer onboarding module

A customer moves from sign-up to “Active Verified Partner” in 18 steps; the system must enforce each gate (KYC, credit, NDA/MSA, first-order delivery) before the next stage opens.

### 4.1 Customer account statuses

Lead → KYC Submitted → KYC Rejected (resubmit) → KYC Verified → Profiled → Agreements Pending → Account Active (Customer ID issued) → First Order in Progress → Active Verified Partner. Admin can also set Suspended or Blacklisted.

### 4.2 Phase 1: registration, KYC and account setup (steps 1–9)

| ID | Step | Requirement |
| --- | --- | --- |
| FR-CO-01 | 1. Sign-up and inquiry intake (self-registration) | Prospect enters a business email on the public sign-up page; the system emails a registration link (rules in NFR-13). Opening the link confirms the email and opens the sign-up form, which captures company name, contact person, phone, location and primary industry. The user chooses to receive an OTP by email or by mobile (SMS), verifies it and sets a password. Create a Lead with a Lead Number and source “Self-registered”. Detect duplicates by GSTIN, email and phone. |
| FR-CO-01a | 1a. Sign-up by invitation | Sales or an RM invites a prospect by entering company name, contact name, email and, optionally, mobile. Duplicates are checked before the invitation is sent. The system emails a personal registration link; the sign-up form opens pre-filled with the invited details, with the email fixed. Same OTP choice, password, Lead creation and duplicate checks as FR-CO-01; the Lead has source “Invited” and is owned by the inviter. Staff see each invitation’s status (Sent, Opened, Registered, Expired, Cancelled) and can resend or cancel it. |
| FR-CO-02 | 2. KYC and company profile | Customer uploads GSTIN, PAN, Company Registration/CIN, factory/office address(es) and bank details. Accept PDF/JPG/PNG up to a configurable size. Show a checklist of mandatory items. |
| FR-CO-03 | 3. Verify business credentials | Auto-verify GSTIN and PAN through government APIs; check name match across documents. Back office reviewer approves or rejects with a reason per document. On rejection, notify the customer to correct and resubmit (loop to step 2). |
| FR-CO-04 | 4. Manufacturing needs and profile audit | Capture processes needed (CNC, VMC, turning, heavy fabrication, cutting, tooling, others), volume estimates, material preferences and typical tolerances as structured fields. |
| FR-CO-05 | 5. RM and engineer assignment | Assign a Relationship Manager and a Technical Sales Engineer, manually or by rules (industry, region, load). Show both on the customer dashboard. Support reassignment with history. |
| FR-CO-06 | 6. Credit / payment terms evaluation | Customer chooses standard terms or requests credit. Standard path: set advance or milestone payment terms. Credit path: Finance runs a credit assessment and approves a credit limit and days, with approval levels by amount. |
| FR-CO-07 | 7. NDA and MSA execution | Generate mutual NDA and Master Service Agreement from templates with customer data. Sign by e-signature; store signed copies with version and validity dates. Block RFQ submission until both are signed. |
| FR-CO-08 | 8. Customer ID and account activation | Generate Unique Customer ID in format EFG-CLT-XXXX. Create or sync the customer in ERP and CRM. Activate portal login. |
| FR-CO-09 | 9. Portal access and training | Grant portal access; show onboarding guide and help content on drawing upload standards (STEP, DWG, DXF, PDF), RFQ creation and the tracking dashboard. Record training completion. |

### 4.3 Phase 2: RFQ, engineering consultation and first order (steps 10–18)

These steps use the shared order lifecycle in sections 6 and 7; the customer-facing requirements are below.

| ID | Step | Requirement |
| --- | --- | --- |
| FR-CO-10 | 10. First RFQ upload | Customer uploads 2D drawings, 3D CAD models, BOM, tolerance specs and quantity per part. Support multi-part RFQs and revisions. Preview common formats in the browser. |
| FR-CO-10A | 10. First RFQ upload: part selections | For each part, the customer (or Sales on an enquiry) picks values from cascading drop-downs whose options come from configuration, not code: 3.1 Material level 1 (Metal / Non-metal); 3.2 Material level 2 (for Metal: Ferrous / Non-ferrous; then the material, e.g. for Non-ferrous: Aluminium, Brass, Copper …); 3.3 Material level 3 (Grade); 3.4 Process level 1 and the levels under it; further fields (e.g. surface treatment) are added the same way. Each field may allow "Other (specify)" with free text, and may be required. A required field must be chosen down to its last level before the RFQ goes to engineering. The chosen material path becomes the part's material. The lists are shown read-only under Settings. |
| FR-CO-11 | 11. Technical feasibility and drawing reading | Back office engineers record feasibility and DFM comments per part (see FR-OR-03 to FR-OR-05). |
| FR-CO-12 | 12. Engineering query resolution | Threaded queries per RFQ and per part between customer and engineers, with attachments and marked-up drawings. Track open/closed queries and response time. |
| FR-CO-13 | 13. Quotation and commercial proposal | Customer sees the formal quotation: price per part, lead time, logistics and terms. Downloadable PDF. |
| FR-CO-14 | 14. Proposal approval | Customer approves, rejects or asks for revision. Rejection leads to revise or archive. Quote validity dates are enforced. |
| FR-CO-15 | 15. PO issuance and order creation | Customer uploads or raises a PO against the approved quote; system creates the Order Number and triggers Operations and Finance. |
| FR-CO-16 | 16. QAP and inspection protocol alignment | Customer reviews and approves the QAP: CTQ parameters, hold points and inspection criteria (eFactory Hub or TPIA). |
| FR-CO-17 | 17. First order production, QC and delivery | Stage-wise tracking on the portal; delivery to worksite or eFactory Hub pick-up point. |
| FR-CO-18 | 18. Delivery completion, feedback and full activation | Capture post-delivery quality feedback (rating plus comments). On first successful order, set status to Active Verified Partner with recurring RFQ access. |

### 4.4 Service commitments the system must support

- Proprietary drawing and IP security through the mutual NDA and access controls (section 8.1)
- A dedicated RM and engineering contact visible to every client
- eFactory Hub quality inspection with full accountability for delivered parts

## 5. Vendor onboarding and validation module

No vendor can receive a live RFQ until it has passed document checks, an on-site location audit, a machine and quality audit, a sample job, and signed the NDA, SLA and QAP; the system must hold the vendor at each failed gate.

### 5.1 Vendor statuses

Applied → Documents Incomplete → Desk Screened → Site Visit Scheduled → Location Verified / Flagged / Rejected → Pre-qualified → Technical Audit → CAPA Requested (re-audit within 30 days) → Technically Approved → Commercials Agreed → Agreements Signed / Agreement on Hold → Active (Vendor ID issued) → Pilot Order → Approved Active Vendor. Admin can set Suspended or Blacklisted.

### 5.2 Phase 1: application, documentation and location validation (steps 1–8)

| ID | Step | Requirement |
| --- | --- | --- |
| FR-VO-01 | 1. Registration intake (self-registration) | Vendor starts from a QR code or public link to the eFactory vendor page (replacing the current Google Form) and enters an email; the system emails a registration link (rules in NFR-13). Opening the link confirms the email and opens the registration form, which captures company name, contact name, mobile, GSTIN and factory location. The full application form (PAN, Udyam MSME, factory address, machinery list with type, make, model, quantity, bed size and precision, bank details and further contacts) follows once the vendor has signed in. The user chooses to receive an OTP by email or by mobile (SMS), verifies it and sets a password. The application has source “Self-registered”. Detect duplicates by GSTIN, email and phone. |
| FR-VO-01a | 1a. Registration by invitation | Vendor Management invites a known vendor by entering company name, contact name, email and, optionally, mobile and GSTIN. Duplicates are checked before the invitation is sent. The system emails a personal registration link; the vendor form opens pre-filled with the invited details, with the email fixed. Same OTP choice, password and checks as FR-VO-01; the application has source “Invited” and is linked to the inviter. Staff see each invitation’s status (Sent, Opened, Registered, Expired, Cancelled) and can resend or cancel it. An invitation does not skip any onboarding gate. |
| FR-VO-02 | 2. Mandatory documents check | System validates required fields and uploads. If incomplete, notify the vendor with the list of missing or incorrect items and loop back. |
| FR-VO-03 | 3. Desk screening and core skill tagging | Verify GSTIN and PAN through government portals or APIs. Reviewer checks machinery list and capacity claims. Tag core skills and assign a preliminary machining tier (configurable tiers). |
| FR-VO-04 | 4. Schedule site visit and geo-audit | Vendor Management schedules the visit, assigns an auditor, and sends the vendor the audit agenda and date. Calendar view of upcoming audits. |
| FR-VO-05 | 5. On-site address and location validation | Auditor uses a mobile-friendly audit form. Verify address against registration documents, electricity bill and factory licence. Capture GPS coordinates automatically and time-stamped facility photos. |
| FR-VO-06 | 6. Address and location verified? | If discrepancies are found or the site does not exist, flag the facility and hold or reject the application with reasons. |
| FR-VO-07 | 7. Infrastructure and facilities assessment | Checklist for workshop layout, floor space, power backup, material handling (cranes, forklifts) and safety compliance, with scores and photos. |
| FR-VO-08 | 8. Preliminary screening approved | System compiles a pre-qualification report (PDF) from steps 3–7 and moves the vendor to technical audit. |

### 5.3 Phase 2: technical audit, compliance and portal activation (steps 9–18)

| ID | Step | Requirement |
| --- | --- | --- |
| FR-VO-09 | 9. Machining and technical capability audit | Inspect each machine (CNC turning, VMC, HMC, lathes, milling, EDM, fabrication, welding, surface/heat treatment). Record make, model, precision limits and calibration status with due dates. |
| FR-VO-10 | 10. Workforce and QMS check | Record operator skills, programmer capability, welding certifications (ASME/AWS), measuring instruments (CMM, gauges) with calibration, and QC inspection protocols. |
| FR-VO-11 | 11. Sample job / trial run | Issue a sample job or accept FAI reports; record measured results against tolerances. |
| FR-VO-12 | 12. Capability and quality approved? | Approve, request CAPA with a re-audit within 30 days (system reminder and due date), or reject if standards are unmet. |
| FR-VO-13 | 13. Commercial rate benchmarking and negotiation | Record hourly machining rates by machine type, material handling costs, capacity commitment and standard payment terms. Compare against benchmarks of other vendors. |
| FR-VO-14 | 14. Sign NDA, SLA and QAP | Generate the mutual NDA, SLA, QAP and Vendor Confidentiality policy from templates; e-sign and store with versions. |
| FR-VO-15 | 15. Agreements signed? | If not signed, keep the agreement on hold pending review, with reminders. |
| FR-VO-16 | 16. Vendor ID and ERP mapping | Generate Unique Vendor ID in format EFG-VND-XXXX. Map the verified machine capabilities and capacity limits in the vendor database and ERP. |
| FR-VO-17 | 17. Portal activation and operator training | Activate vendor portal login; training content on receiving anonymous drawings by eFactory Ref No., quoting and QC report submission. Record completion. |
| FR-VO-18 | 18. First pilot order | Allow only low-risk pilot jobs until the first order passes Hub hold-point inspection; then set Approved Active Vendor. |

### 5.4 Vendor performance (ongoing)

**FR-VO-19** Maintain a vendor scorecard: on-time delivery, inspection pass rate, rejection and rework rate, quote response time and price competitiveness. Use it in vendor selection and periodic re-audits.

## 6. Order lifecycle: pre-order to order confirmation

Sales owns an enquiry from lead to confirmed order (steps 1–11); the system must anonymise every drawing before any vendor sees it and must keep the customer’s quote separate from vendor quotes.

### 6.1 Enquiry statuses

Lead Created → Details Incomplete → In Back Office Review → Queries Open → Sent to Vendors → Not Quoted (closed) → Quoted → Follow-up → Won (Order Confirmed) / Lost / Archived.

| ID | Step | Requirement |
| --- | --- | --- |
| FR-OR-01 | 1. Client registration and lead generation | Capture company name, GST No., mobile, email, requirements, enquiry drawings and PO (if available). Generate a Lead Number. Existing customers raise RFQs directly from the portal (FR-CO-10). |
| FR-OR-02 | 2. Verify client details | Sales verifies details. If wrong or missing, notify the client to correct and resubmit (loop to step 1). |
| FR-OR-03 | 3. Send enquiry drawing to back office | Route the enquiry to a Back Office drawing-reading and machining expert queue, with assignment and due time. |
| FR-OR-04 | 4. Anonymise drawings and assign Ref No. | Remove client name, logo and identifiers from drawings and templates. Assign a unique eFactory Ref No. Keep the original and the anonymised version linked but stored separately. Provide a re-title-block tool and a checklist the engineer must confirm before release. |
| FR-OR-05 | 5. Back office review and query resolution | Engineers raise technical queries; Sales coordinates with the client. Store queries and answers against the RFQ and part. |
| FR-OR-06 | 6. Send clear drawings to vendors | Shortlist vendors by matching required process, material, size, tolerance and quantity to vendor capability and scorecard. Send the anonymised RFQ to several vendors at once, with a quote due date. Vendors see only the eFactory Ref No. |
| FR-OR-07 | 7. Feasibility check: decide to quote? | Compare vendor responses (price, lead time, feasibility remarks) side by side. If no feasible vendor or the job is not viable, do not quote, notify the client and close the enquiry with a reason. |
| FR-OR-08 | 8. Prepare quote and Quotation No. | Build the customer quote from the selected vendor cost plus margin, material, inspection, logistics and taxes. Margin rules and approval levels are configurable. Generate a Quotation Number and PDF; send to the client. Vendor cost and identity never appear on the customer quote. |
| FR-OR-09 | 9. Follow-up after quote | Schedule follow-up tasks and reminders for Sales; log calls and emails. Support quote revisions with version numbers. |
| FR-OR-10 | 10. Order confirmed by client? | If not confirmed, follow up or archive the enquiry with a lost reason. |
| FR-OR-11 | 11. Generate Order No. and trigger notifications | On PO receipt, generate the Order Number and notify Client, Post-Sales (Operations), Corporate and Finance. Lock the quoted price and specifications to the order. |

## 7. Post-sales operations: production to delivery

Operations takes full ownership once an order is confirmed (steps 12–24); the system must block dispatch until inspection passes, QC documents are approved, and customer payment is received.

### 7.1 Order statuses

Confirmed → Accepted by Operations → Vendor PO Issued → In Production → At Hold Point → Inspection Passed / Failed (rework) → QC Docs Approved → Awaiting Payment → Dispatch Cleared → In Transit → Delivered → Completed → Feedback Received. Cancelled and On Hold are allowed with reasons.

| ID | Step | Requirement |
| --- | --- | --- |
| FR-PS-12 | 12. Post-sales handover and acceptance | Operations accepts the order from Sales in the system; ownership, timestamps and handover notes are recorded. Unaccepted orders escalate after a set time. |
| FR-PS-13 | 13. Operations signal to vendors | Send approved drawings, formats and specifications to the machining vendor (vendor PO), raw material vendor (if material included), logistic partner and TPIA vendor, each with their own view. |
| FR-PS-14 | 14. Hold-point inspections | Schedule hold-point inspections (raw, semi-finished, finished) per the QAP, at the eFactory Hub by default; at the vendor location only with a recorded reason. Inspector records results against CTQ parameters, photos and measurement reports. Failed inspection creates a rework or NCR task. |
| FR-PS-15 | 15. QC document verification and client approval | Quality verifies QC documents (inspection reports, material test certificates, FAI). Client reviews and approves on the portal. |
| FR-PS-16 | 16. Payment received from client? | Check payment against the agreed terms (advance, milestone or credit limit). If not received, notify the client that payment is required and hold dispatch. Material is not lifted from the machining vendor before this check. |
| FR-PS-17 | 17. Dispatch clearance from client | Client gives formal dispatch clearance on the portal; record who and when. |
| FR-PS-18 | 18. Trigger logistic partner and show ETA | Create a shipment request to the logistic partner. Show estimated delivery to the client including a 2–3 day quality inspection buffer. Generate e-way bill and delivery documents where required. |
| FR-PS-19 | 19. Delivery scope routing | If delivery is in eFactory scope, deliver directly to the client’s works. If in client scope, deliver ready items to the eFactory Hub pick-up point and notify the client to collect. |
| FR-PS-20 | 20. Schedule payment to vendor | Schedule vendor payment as per agreed vendor terms, not back-to-back with customer receipt. Link payment to vendor invoice and inspection pass. |
| FR-PS-21 | 21. Order delivered? | Track transit status; if not delivered, notify the client of pending delivery and keep tracking. Capture proof of delivery (signature, photo, GRN). |
| FR-PS-22 | 22. Update status: order completed | Mark the order completed in the system and sync with ERP. |
| FR-PS-23 | 23. Post-delivery quality feedback | Send a feedback request; capture rating and comments. Low ratings open a complaint ticket. Feedback feeds the vendor scorecard. |
| FR-PS-24 | 24. Order completed / client satisfied | Close the order. For a first order, upgrade the customer to Active Verified Partner (FR-CO-18) and the vendor to Approved Active Vendor (FR-VO-18). |

### 7.2 Production tracking

**FR-PS-25** Vendors update stage-wise progress (material received, machining started, hold point reached, finished, ready for pick-up) on the vendor portal. The customer sees the same stages with the vendor’s identity hidden.

**FR-PS-26** Show planned versus actual dates per stage; alert Operations when a stage is late.

## 8. Cross-cutting requirements

Five capabilities serve all three processes: confidentiality, documents, notifications, payments, and numbering.

### 8.1 Vendor and customer confidentiality

This is the core business rule: customers never learn which vendor made their parts, and vendors never learn who the customer is.

- **FR-CF-01** Vendor users can access only anonymised drawings and records identified by eFactory Ref No.
- **FR-CF-02** Customer-facing screens, notifications, documents and tracking never show vendor name, location or contact.
- **FR-CF-03** Drawing release to vendors requires a completed anonymisation checklist and a second-person check (configurable).
- **FR-CF-04** Hold-point inspections default to the eFactory Hub; an inspection at the vendor site needs a recorded justification.
- **FR-CF-05** Watermark drawings downloaded by vendors with the vendor ID and date; log every view and download.
- **FR-CF-06** No direct messaging between customer and vendor; all communication goes through eFactory users.

### 8.2 Document management

- **FR-DM-01** Central store for KYC documents, drawings, CAD models, BOMs, quotes, POs, agreements, inspection reports, certificates, invoices and delivery proofs.
- **FR-DM-02** Version control for drawings and quotes; each order locks to specific revisions.
- **FR-DM-03** Expiry tracking for agreements, certifications and calibration, with reminders 30 days before expiry.
- **FR-DM-04** Template engine for NDA, MSA, SLA, QAP, quotation and PO documents.
- **FR-DM-05** E-signature integration with signed-copy storage.

### 8.3 Notifications and tasks

- **FR-NT-01** Email, SMS and WhatsApp notifications on every status change named in sections 4 to 7, with editable templates.
- **FR-NT-02** In-app task inbox per user with due dates, SLAs and escalation to the manager when overdue.
- **FR-NT-03** Customers and vendors can choose notification channels.
- **FR-NT-04** SMS and WhatsApp messages go only to a mobile number verified by OTP. A user who verified by email OTP is asked to verify their mobile before SMS or WhatsApp alerts can be switched on; until then their notifications go by email and in-app. Changing the mobile number clears its verification.

### 8.4 Payments and finance

- **FR-FN-01** Customer payment terms: advance, milestone or credit (limit and days).
- **FR-FN-02** Record customer receipts against orders; block dispatch when the required payment is missing (FR-PS-16).
- **FR-FN-03** Vendor payment schedule by vendor terms, independent of customer receipt (FR-PS-20).
- **FR-FN-04** GST-compliant invoices, credit notes and e-way bills, through the ERP.
- **FR-FN-05** Margin per order: customer price minus vendor, material, inspection and logistics cost.

### 8.5 Number and ID formats

| Record | Format | Generated at |
| --- | --- | --- |
| Lead Number | Configurable, for example EFG-LD-YYYY-NNNNN | Enquiry step 1 / customer step 1 |
| Customer ID | EFG-CLT-XXXX | Customer step 8 |
| Vendor ID | EFG-VND-XXXX | Vendor step 16 |
| eFactory Ref No. | Configurable, no customer data in it | Enquiry step 4 |
| Quotation Number | Configurable, with revision suffix | Enquiry step 8 |
| Order Number | Configurable | Enquiry step 11 / customer step 15 |

### 8.6 Workflow statuses and gates

**FR-WF-01** Enquiry, order, customer and vendor records each follow the status lists in sections 4.1, 5.1, 6.1 and 7.1. Transitions happen only through defined workflow actions, each with an allowed role, required fields and a logged reason for any rejection, hold or cancellation.

**FR-WF-02** Hard gates the system enforces: no RFQ before KYC and NDA/MSA; no vendor RFQ before anonymisation is confirmed; no live job for a vendor before approval; no dispatch before inspection pass, QC approval, required payment and customer clearance.

### 8.7 Back-office lists and search

**FR-SR-01** The back-office Customers and Vendors lists have a free-text search box alongside the status filter.

- **Customers:** one phrase is matched, case-insensitively and anywhere in the value, against company and legal name, Lead Number, Customer ID, GSTIN, PAN, CIN, location, primary industry, and contact name, email and mobile.
- **Vendors:** the same, against company and legal name, Vendor ID, GSTIN, PAN, Udyam number, factory location, address, city, state and pincode, and contact name, email and mobile.
- **Mobile numbers** match on digits, ignoring spaces, dashes and the +91 prefix.
- **Combining:** search and status filter work together.
- **Typing:** results update as the user types, after a short pause.
- **Search box:** Escape clears it.
- **Saved in the page address:** the search and the filter survive opening a record and coming back, and the list can be shared as a link.
- **Never searched:** bank details.
- **Who sees results:** only staff who may already view that list. Search never widens what a role can see, so customers and vendors cannot search each other (FR-CF-01, FR-CF-02).

## 9. Data model and integrations

About 20 core entities cover the three processes; the platform is the system of record for workflow and documents, and the ERP stays the system of record for accounting.

### 9.1 Core entities

| Entity | Key fields | Related to |
| --- | --- | --- |
| Customer | Customer ID, legal name, GSTIN, PAN, CIN, addresses, industry, status, RM, engineer, payment terms, credit limit | Contacts, KYC documents, RFQs, orders, agreements |
| Customer contact / user | Name, role, email, mobile, permissions | Customer |
| Vendor | Vendor ID, legal name, GSTIN, PAN, Udyam, address, GPS, tier, status, scorecard | Machines, audits, agreements, rates, vendor POs |
| Machine | Type, make, model, bed size, precision, calibration date and due date | Vendor |
| Audit | Type (location, infrastructure, technical, QMS), auditor, date, checklist results, photos, GPS, outcome, CAPA due date | Vendor |
| Agreement | Type (NDA, MSA, SLA, QAP, confidentiality), version, signed date, expiry, file | Customer or vendor |
| Lead / enquiry | Lead Number, source, requirement, status, owner | Customer, RFQ |
| RFQ | eFactory Ref No., parts, quantity, due date, status | Enquiry, parts, vendor quotes |
| Part | Drawing (original and anonymised), CAD, BOM, material, tolerance, revision | RFQ, order line |
| Engineering query | Part, question, answer, status, raised by | RFQ |
| Vendor quote | Vendor, part, price, lead time, feasibility remarks | RFQ |
| Customer quotation | Quotation No., revision, lines, margin, validity, status | RFQ, order |
| Order | Order Number, customer PO, lines, delivery scope, status, owner | Quotation, vendor POs, inspections, shipments, invoices |
| Vendor PO | Number, vendor, lines, due date, terms | Order |
| QAP / inspection plan | CTQ parameters, hold points, location (Hub/TPIA) | Order |
| Inspection | Hold point, inspector, result, measurements, photos, NCR | Order, vendor PO |
| Shipment | Logistic partner, pick-up, ETA, tracking, proof of delivery | Order |
| Payment | Direction (in/out), amount, date, reference, status | Order, invoice |
| Feedback / complaint | Rating, comments, ticket status | Order, vendor scorecard |
| Audit log | User, action, record, old and new value, time | All |

### 9.2 Integrations

| System | Purpose | Direction |
| --- | --- | --- |
| ERP (to be confirmed) | Customer and vendor masters, invoices, POs, payments, inventory | Two-way |
| CRM (to be confirmed, or built in) | Leads, follow-ups, account history | Two-way |
| GSTIN and PAN verification API | Validate customer and vendor tax IDs | Outbound call. Provider to be chosen; until then a fake verifier in the code checks format and GSTIN check digit and returns fixed test results |
| E-signature provider | NDA, MSA, SLA, QAP signing | Two-way |
| Payment gateway / bank feed | Customer receipts and vendor payouts | Two-way |
| Logistics partner | Pick-up booking, tracking, ETA, proof of delivery | Two-way |
| E-invoice and e-way bill (GST portal) | Statutory documents | Outbound |
| Email, SMS, WhatsApp | Notifications and OTP | Outbound. Providers to be chosen; until then fake senders log messages instead of sending them |
| Maps / geolocation | Auditor GPS capture and address check | Outbound |
| CAD viewer | Browser preview of STEP, DWG, DXF, PDF | Embedded |

## 10. Non-functional requirements

The platform holds customers’ proprietary drawings, so security and confidentiality carry the most weight; the targets below are proposals for eFactory to confirm.

| ID | Area | Requirement |
| --- | --- | --- |
| NFR-01 | Security | TLS in transit, AES-256 at rest for files and database. Role-based access with field-level masking. |
| NFR-02 | Authentication | Password plus an OTP; the customer or vendor user chooses whether the OTP goes to email or mobile (SMS), and can change this in their profile or pick the other channel on the login screen. Two-factor (TOTP) for all back office users, mandatory for `FACTORY_HUB_SUPER_ADMIN`, `FACTORY_HUB_ADMIN` and `FACTORY_HUB_FINANCE`. Passwords of at least 12 characters, with common passwords rejected, stored only as Argon2id hashes; 5 failed logins lock the account for 15 minutes; password reset through an emailed single-use link (rules as NFR-13). Session timeout after inactivity. |
| NFR-03 | IP protection | Signed, time-limited URLs for drawing downloads; watermarking; download and view logs. |
| NFR-04 | Data protection | Comply with India’s Digital Personal Data Protection Act, 2023. Data hosted in India. |
| NFR-05 | Availability | 99.5% monthly uptime for the portals; planned maintenance outside working hours (IST). |
| NFR-06 | Performance | Pages load in under 3 seconds at normal load; uploads up to 200 MB per CAD file with resumable upload. |
| NFR-07 | Scalability | Support at least 1,000 customers, 500 vendors and 5,000 active orders in the first phase without redesign. |
| NFR-08 | Usability | Responsive web for desktop, tablet and phone; auditor and vendor progress screens usable on a phone in the field. English first; Hindi as a later option. |
| NFR-09 | Auditability | Immutable audit log retained for at least 8 years (to cover statutory record keeping). |
| NFR-10 | Backup and recovery | Daily backups, point-in-time restore; recovery point under 24 hours and recovery time under 4 hours. |
| NFR-11 | Configurability | Workflow steps, approval levels, SLAs, numbering formats, checklists and templates editable by Admin without code changes. |
| NFR-12 | Integration | REST APIs with authentication and webhooks for status events. |
| NFR-13 | Registration links | Registration and invitation links are single-use, carry a random token stored only as a hash, and expire after an Admin-set period (24 hours for self-registration, 7 days for invitations, 1 hour for password reset). Resending makes earlier links invalid. Link requests are rate-limited per email and IP. The self-registration page gives the same response whether or not the email is already registered, so it cannot be used to discover accounts. Every link sent, opened and used is audit-logged. |

## 11. Reports, phasing and open questions

### 11.1 Dashboards and reports

| Report | Audience | Measures |
| --- | --- | --- |
| Sales pipeline | Sales, Management | Leads, RFQs, quotes sent, win rate, quote turnaround time, lost reasons |
| Onboarding funnel | Sales, Vendor Management | Customers and vendors at each status, time spent per stage, rejection reasons, split by source (self-registered or invited) and invitation conversion rate |
| Operations board | Operations | Orders by status, late stages, hold-point results, dispatch holds |
| Quality | Quality, Management | Inspection pass rate, NCRs, rework, complaints by vendor and part |
| Vendor scorecard | Vendor Management | On-time delivery, quality, response time, price |
| Finance | Finance, Management | Receivables, credit exposure, vendor payables, margin per order and customer |
| Customer dashboard | Customer | Open RFQs, quotes, orders, stage tracking, documents, invoices |
| Vendor dashboard | Vendor | Open RFQs to quote, vendor POs, due dates, payments |

### 11.2 Suggested release phases

1. **Phase 1 (core):** customer and vendor registration with KYC, back office review, RFQ with anonymisation, vendor quoting, customer quotation, order creation, basic tracking, notifications.
2. **Phase 2 (operations):** QAP, hold-point inspections, QC documents, payment gate, dispatch, logistics, delivery routing, feedback, vendor field audit app.
3. **Phase 3 (scale):** ERP/CRM two-way sync, e-signature, payment gateway, vendor scorecard automation, analytics, WhatsApp.

### 11.3 Open questions

Open questions and the decisions already made are kept in one place: the [eFactory decision log](eFactory%20decision%20log.md). The three flowcharts differ in places (PO at enquiry, NDA timing, QAP pricing); those questions are O-02 to O-04 there (O-02, PO at enquiry, is decided: D-39). RFQ intake and anonymisation follow D-41 to D-43.
