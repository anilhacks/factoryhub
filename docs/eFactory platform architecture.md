Solution architecture · v1 draft

# eFactory platform architecture

One responsive web app for customers, vendors and eFactory staff, talking to a REST API built as a modular monolith on PostgreSQL. Customer and vendor identities are kept apart by design: vendors only ever reach anonymised drawings, stored in a separate bucket.

**Front end** React 19 + TypeScript, one responsive codebase with three role-based portals and a field-audit PWA

**Backend** Java 21 + Spring Boot 4 modular monolith (Spring Modulith), 16 domain modules, REST /api/v1 with OpenAPI 3.1

**Data** PostgreSQL 16, Redis, S3-compatible object storage, message queue for domain events

**Hosting** AWS Mumbai (ap-south-1), containers, data kept in India

Every request goes through one API gateway into a single deployable backend split into domain modules. The yellow store is the confidentiality boundary: vendor-facing endpoints can only read the anonymised bucket.

[Principles](#principles) [Front end](#frontend) [Backend modules](#backend) [REST API](#api) [Database](#data) [Workflow & events](#events) [Sequence diagrams](#sequences) [Security](#security) [Deployment](#deploy) [Open decisions](#open)

## Start as one well-split system, not many services

A modular monolith ships faster for a first release and keeps transactions simple, while module boundaries let any part become its own service later.

| Principle | What it means in practice |
| --- | --- |
| Modules own their data | Each backend module has its own PostgreSQL schema. Other modules read it only through that module's service interface or its events, never by joining across schemas. |
| API first | Every screen uses the same public REST API, described in OpenAPI 3.1. ERP, mobile and partner integrations use it too. |
| Confidential by construction | Vendor endpoints never return customer fields; customer endpoints never return vendor fields. This is enforced in the API layer and again by row-level security in the database. |
| Workflow as data | Statuses, gates, approval levels and SLAs from the process flows live in configuration that admins can change, not in code. |
| Events for side effects | Notifications, ERP sync, scorecards and reports react to domain events from a queue, so a slow integration never blocks a user. |
| Everything audited | Each change to customers, vendors, drawings, quotes, orders and payments writes an audit log entry with who, when, before and after. |

## One responsive web app serves three audiences

A single React codebase builds the customer portal, vendor portal and back office. The user's role decides which routes and menus load. Layouts work from 360px phones to wide desktop screens.

| Concern | Choice |
| --- | --- |
| Framework | React 19 + TypeScript, built with Vite; React Router with role-guarded routes |
| UI kit | Tailwind CSS with a small eFactory component library (buttons, tables, status chips, steppers, forms) |
| Data fetching | TanStack Query against the REST API; typed client generated from the OpenAPI spec |
| Forms | React Hook Form + Zod schemas generated from the OpenAPI spec, so client checks match the server's Bean Validation rules |
| Responsive approach | Mobile-first CSS grid and flex; tables collapse to stacked cards under 600px; 44px touch targets |
| Field app | Same app installed as a PWA for auditors and inspectors: camera upload, GPS capture, offline queue for poor factory signal |
| Files | Direct browser upload to object storage through short-lived presigned URLs; resumable for CAD files up to 200 MB |
| Drawing viewer | Browser's own viewer for PDF, JPG and PNG; dxf-viewer for DXF; occt-import-js with three.js for STEP, both loaded only when opened; DWG download-only (D-40). Watermark overlay on vendor views (EP-17) |
| Languages | English first, i18n keys ready for Hindi |

### Portals and their main screens

| Portal | Users | Screens |
| --- | --- | --- |
| Customer | Customer admin and sub-users | Sign-up from an emailed link (self or invited), KYC upload, agreements, dashboard, new RFQ, RFQs and quotes, PO upload, QAP approval, order tracking, dispatch clearance, payments, documents, feedback |
| Vendor | Vendor admin and operators | Registration from an emailed link (self or invited), audit status, RFQs by eFactory Ref No., quote form, purchase orders, stage updates, QC report upload, payments, profile and machines |
| Back office | Sales, engineering, vendor management, operations, quality, logistics, finance, admin | Dashboard, invitations, leads and RFQs, anonymisation, vendor comparison, quotations, customers, vendors, orders, inspections, dispatch, finance, reports, settings |
| Field PWA | Auditors, inspectors | Assigned audits, location check with GPS and photos, machine and QMS checklists, hold-point inspection results |

## Sixteen backend modules, one per business domain

Each module is a top-level Java package with its controllers (REST), services, repository and schema. Modules talk through published service interfaces inside the process and publish domain events for everything else; Spring Modulith verifies in a test that no module reaches into another's internals.

### Identity & access

eFactory's own user management (no external identity provider): emailed registration links, invitations from back office, sign-up, passwords, OTP by the user's chosen channel (email or mobile), login, token issuing, the static role catalogue from configuration, role assignment, sub-users, two-factor.

`iam: user, user_role, invitation, registration_link, refresh_token`

### Customer

Leads, company profile, KYC review, manufacturing needs, RM assignment, payment terms, Customer ID.

`customer: customer, contact, kyc_document, needs_profile`

### Vendor

Registration, desk screening, skills and tier, machines, commercials, Vendor ID, scorecard.

`vendor: vendor, machine, rate_card, scorecard`

### Field audit

Site visits, GPS and photo evidence, infrastructure, technical and QMS checklists, CAPA timers.

`field_audit: checklist_item, audit, audit_score, evidence_photo, machine_check, certificate, sample_job, measurement, capa`

### RFQ & engineering

RFQs, parts, revisions, feasibility and DFM notes, engineering queries with the client. Each part revision keeps its configured selections (material, process …; D-67) as JSON in `part_revision.selections`; the option trees come from `rfq-selections.yml` and are served by `GET /rfqs/part-selections`. Public API `RfqQuoting` gives the quotation module the parts vendors may see and moves the RFQ (send-to-vendors, no-quote).

`rfq: rfq, part, part_revision, revision_file, rfq_status_history, part_review, query, query_message`

### Anonymisation

Strips client identity, assigns eFactory Ref No., checklist, second check, release to vendors.

`anon: ref_number, anonymised_file, release, setting`

### Quotation

Vendor shortlist and invites, watermarked and logged vendor downloads, vendor quotes, comparison and choice per part (D-47 to D-49); then the customer quotation (D-52 to D-56): costing sheet with margin per line, approval below the threshold, Quotation Number and PDF from a template, client decision on the portal, revisions, follow-ups, expiry reminders and lost reasons. Publishes `QuotationAccepted`. Uses `VendorDirectory` (vendor), `ReleasedDrawings` (anonymisation) and `Watermarks` (documents).

`quote: vendor_invite, vendor_quote, vendor_quote_line, part_selection, vendor_download, quotation, quotation_line, activity, lost_reason, lost_enquiry, setting`

### Order

Customer PO, Order Number, handover to Operations, vendor POs, order status. Built for EP-19, ST-20.1 and ST-20.2 (D-57 to D-60): PO against the accepted quotation with a 0.5% value check, Order Number on confirmation with prices, revisions, vendor and cost locked, Operations acceptance with escalation, one vendor PO per vendor with the current release's anonymised drawings, vendor acknowledgement or query. Publishes `OrderCreated`. Uses `AcceptedQuotations` (quotation), `RfqQuoting` (RFQ), `ReleasedDrawings` (anonymisation), `VendorDirectory` (vendor) and `Watermarks` (documents).

`orders: sales_order, order_line, vendor_po, vendor_po_line, vendor_po_file` (schema `orders`, as ORDER is a reserved SQL word)

### Production tracking

Stage updates from vendors, planned versus actual dates, late-stage alerts. Built for ST-21.1, ST-21.2 and part of ST-21.3 (D-61): configured stages reported in order on an acknowledged vendor PO, with a note and a staff-only photo; planned dates split up to the PO due date and editable; staff corrections with a reason; client tracking by stage name only. Uses `VendorPurchaseOrders` (order), which also moves the order to In production.

`prod: stage_plan, stage_update`

`prod: stage_plan, stage_update`

### Quality & inspection

QAP, CTQ parameters, hold points, inspection results, NCRs, QC document approval. Built for EP-22 (D-64 to D-66): a QAP per order written by Quality and approved by the client; production stages carry the hold point they reach, and `QualityGates` (called by production) refuses a hold-point stage before the QAP is approved and the next stage until the hold point is cleared; inspections per vendor PO and hold point, scheduled at the Hub by default, results per CTQ decide pass or fail; a failure opens an NCR (rework or reject: re-inspection; use as is: client concession); QC documents verified by Quality (cleaned copies when the vendor shows) and approved by the client as a pack. `QualityGates.dispatchReady` is the quality part of the dispatch gate for EP-24. Uses `VendorPurchaseOrders` (order).

`quality: qap, hold_point, ctq_parameter, inspection, inspection_measurement, inspection_file, ncr, qc_document, qc_pack`

### Logistics

Shipment booking, delivery scope routing, ETA, tracking, proof of delivery. Built for EP-24 (D-70): the client's dispatch clearance; the dispatch gate (gate bean `order-dispatch-ready` on the order's system action `dispatch`) combining `QualityGates.dispatchMissing`, `OrderPayments.position` and the clearance; one shipment per order booked by Logistics (partner by name until O-06, scope factoryHub delivery or client collection at the hub pick-up point, ETA = pick-up + transit days + `factoryhub.logistics.inspection-buffer-days`), which moves the order to Dispatched through `OrderFulfilment`; tracking and proof of delivery entered by hand (adapters ST-27.5, ST-27.6 later); delivery moves the order to Delivered and publishes `OrderDelivered`. The client never sees the partner, docket, notes or vendor.

`logistics: dispatch_clearance, shipment, tracking_event, pod_file`

### Finance & payments

Credit limits, receipts, payment gate before dispatch, vendor payment schedule, invoices via ERP. Built for EP-23 (D-68, D-69): receipts entered by Finance (gateway later, O-16), payment position per order (`OrderPayments`: paid, part paid, awaiting payment, released for dispatch by Finance with a reason, the interim for O-05), payment request on dispatch clearance, other costs and the margin (`finance:view` only), vendor invoices and payables due by the PO's terms from the later of invoice date and inspection pass (`QualityGates.inspectionPassed`), independent of client receipts. Credit limits and ERP invoice references come later (ST-23.5, ST-27.2).

`finance: receipt, order_payment, order_cost, vendor_payable` (later: `credit_limit`, `invoice_ref`)

### Documents & e-sign

File records, presigned URLs, templates, NDA/MSA/SLA/QAP signing, expiry reminders.

`docs: file, template, agreement, signature`

### Workflow engine

Status machines, gates, approval levels, SLAs, escalations, task inbox.

`wf: definition, instance, task, history`

### Notification

Email, SMS, WhatsApp and in-app messages from templates, user preferences.

`notify: template, message, preference`

### Reporting & audit log

Dashboards, KPIs, exports, immutable audit trail of every change. Phase 1 portal dashboards are composed in the web app from the modules' own list endpoints (D-62); the `report` views arrive with the phase 3 reports.

`report: views; audit: audit_entry`

### Inside one module

Controller (Spring MVC `@RestController`, Jakarta Bean Validation, Spring Security method guards) → application service (use cases, `@Transactional` boundaries) → domain model (rules, state transitions) → repository (Spring Data JPA with Hibernate, own schema). An outbox table in the same transaction holds events (Spring Modulith's event publication registry), and a relay publishes them to the queue, so events are never lost or sent for rolled-back changes.

### Backend libraries

| Concern | Choice |
| --- | --- |
| Runtime | Java 21 (LTS), Spring Boot 4.x, Spring Modulith 2.x, built with Gradle (Kotlin DSL) |
| Web and API docs | Spring MVC; springdoc-openapi generates the OpenAPI 3.1 spec, checked in CI against the committed contract |
| Security | Spring Security with the platform's own authentication: Argon2id password hashing, JWTs issued and validated by the Identity & access module (Nimbus JOSE), TOTP for two-factor; role catalogue and permissions loaded from `roles.yml` at start-up |
| Persistence | Spring Data JPA + Hibernate, HikariCP; each pooled connection switches to the NOLOGIN role `factoryhub_app` and is tagged with the caller's tenant (`app.tenant_id`, `app.all_tenants`) for row-level security (D-63) |
| Migrations | Flyway, one migration folder per module schema |
| Mapping | MapStruct for entity-to-DTO mapping, with separate DTOs per audience (customer, vendor, back office) |
| Messaging | Spring AMQP for RabbitMQ, or Spring Cloud AWS for SQS/SNS |
| Cache and locks | Spring Data Redis; ShedLock for scheduled jobs across instances |
| Files | AWS SDK for Java v2 (S3 presigner) |
| Observability | Spring Boot Actuator, Micrometer, OpenTelemetry Java agent |
| Testing | JUnit 5, Spring Modulith module boundary tests; integration tests against real PostgreSQL and Redis (locally the shared development containers, in CI service containers) |

## A versioned REST API with one set of conventions

JSON over HTTPS at `/api/v1`, resources named as plural nouns, actions as sub-resources. The OpenAPI spec is the contract between front end and backend.

| Convention | Rule |
| --- | --- |
| Auth | Own login (password plus OTP, no external identity provider); platform-issued JWT access token (15 min, ES256, signing key in AWS KMS) plus a refresh token that rotates on every use and is stored only as a hash; role codes and tenant (customer or vendor ID) as claims |
| Methods | GET reads, POST creates or triggers an action (`POST /orders/{id}/accept`), PATCH updates fields, DELETE only where allowed |
| Errors | RFC 9457 problem+json with a stable `code`, for example `KYC_DOCUMENT_MISSING` |
| Lists | Cursor pagination (`?cursor=&limit=50`), filters as query parameters, `sort=-createdAt` |
| Safe retries | `Idempotency-Key` header on POSTs that create quotes, orders or payments |
| Concurrency | `ETag` / `If-Match` on quotes, orders and profiles to stop overwrites |
| Files | `POST /files/upload-urls` returns a presigned URL; the client uploads, then attaches the file ID to the record |
| Webhooks in | `/api/v1/webhooks/{provider}` for e-sign, payment gateway and logistics, verified by signature |
| Webhooks out | Signed status events for ERP and partners, retried with back-off |
| Limits | Per-user and per-IP rate limits at the gateway; 429 with `Retry-After` |

### Main endpoints

| Area | Endpoint | Used for |
| --- | --- | --- |
| Auth | `POST /auth/registration-links` | Self-registration: email a registration link (`{email, audience}`); always 202, whether or not the email exists |
|  | `POST /auth/links/open` | Check an emailed link (token in the body, never the URL) and return what its page needs: purpose, email, invitation pre-fill |
|  | `POST /auth/signup/customer · /auth/signup/vendor · /auth/signup/staff · /auth/signup/member` | Complete sign-up with the link token, form data, password and OTP channel; returns the second step. `member` is a user invited by their company's admin |
|  | `POST /auth/login` | Email and password; returns the second step (OTP, TOTP or TOTP enrolment) |
|  | `POST /auth/otp/send · /auth/otp/verify` | Send a new code, on the same or the other channel (`EMAIL` or `MOBILE`); verify it and start the session |
|  | `POST /auth/totp/enrol · /auth/totp/verify` | Authenticator set-up for staff roles that require it; verify an authenticator or recovery code |
|  | `POST /auth/token/refresh · /auth/logout` | New access token from the HttpOnly refresh cookie (rotated); end the session |
|  | `POST /auth/password-reset · /auth/password-reset/complete` | Email a reset link (always 202); set the new password, ending every session |
| Invitations | `POST /invitations · GET /invitations` | Back office invites a customer (Sales) or vendor (Vendor Management); list with status |
|  | `POST /invitations/{id}/resend · /cancel` | Resend (earlier links stop working) or cancel |
| Users and roles | `GET /roles` | Read the role catalogue (codes, names, which roles the caller may assign) |
|  | `GET /me` | The signed-in user |
|  | `POST /staff-users · GET /staff-users` | Create eFactory staff (emailed set-up link) and list them |
|  | `PUT /staff-users/{id}/roles` | Replace roles; refused if the caller may not grant a role or it would remove the last System Admin; ends the user's sessions |
|  | `POST /staff-users/{id}/deactivate · /reactivate · /resend-link` | Deactivate (sessions end at once), reactivate, resend the set-up link |
| Team | `GET /team · GET /team/roles · POST /team` | Customer and vendor admins list their company's users, the roles they may give, and invite a user (ST-01.4) |
|  | `PUT /team/{id}/role · POST /team/{id}/deactivate · /reactivate · /resend-link` | One role per user; refused for their own account, for roles they may not grant and for the last super admin |
| Customers | `GET /customers/me/kyc · PUT /customers/me/kyc/profile · PUT /customers/me/kyc/documents/{code} · POST /customers/me/kyc/submit` | Customer fills in KYC, attaches uploaded files to checklist items, submits (gate: checklist complete) |
|  | `GET /customers?status=&q= · GET /customers/{id}` | Back office list (optional status and free-text `q`, FR-SR-01) and detail with KYC, tax ID check, contacts, history and allowed actions |
|  | `POST /customers/{id}/kyc/tax-id-check · /kyc/documents/{documentId}/decision · /kyc/decision` | Re-run the GSTIN/PAN check, approve or reject one document, verify the KYC or return it with a note |
|  | `GET · POST /settings/kyc-requirements · PUT /settings/kyc-requirements/{id}` | The KYC checklist, admin-maintained (D-24) |
|  | `GET /customers/me/account · PUT /customers/me/payment-terms · PUT /customers/me/agreements/{agreementId}/signed-copy` | Customer's set-up progress, contacts and RFQ availability; choose Advance or Milestone terms; attach the signed NDA or MSA (upload fallback, D-31) |
|  | `GET /customers/{id}/account · PUT /customers/{id}/needs-profile` | Back office set-up view; needs profile (processes, materials, volumes, tolerances), which moves KYC Verified to Profiled |
|  | `GET /customers/assignment-candidates · PUT /customers/{id}/assignment · POST /customers/{id}/assignment/auto` | Relationship managers and engineers with their customer count; assign by hand or to the least loaded (D-32) |
|  | `POST /customers/{id}/agreements/send · /agreements/{agreementId}/decision · /agreements/{kind}/renew` | Generate NDA and MSA from the current templates; verify a signed copy with validity dates or reject it with a reason; start a renewal |
|  | `POST /customers/{id}/activate` | Issue the Customer ID (EFG-CLT-0001), Account Active, `CustomerActivated`, welcome email (gate: profile, team, terms, both agreements in force) |
|  | `POST /customers/{id}/credit-requests` | Ask for credit terms (waits for O-08) |
| Vendors | `GET · PUT /vendors/me/application · PUT /…/contacts · PUT /…/documents/{code}` | Vendor fills in the full application (FR-VO-01) |
|  | `POST /vendors/me/application/machines · PUT · DELETE /…/machines/{machineId} · POST /…/submit` | Machines (one or many at once), submit; an incomplete application becomes Documents Incomplete with the missing list |
|  | `GET /vendors?status=&q= · GET /vendors/{id}` | Back office list (optional status and free-text `q`, FR-SR-01) and detail with application, screening and history |
|  | `POST /vendors/{id}/screening/tax-id-check · /machines/{machineId}/claim · PUT /vendors/{id}/screening` | Desk screening: tax IDs, accept or query machine claims, skills, preliminary tier, note |
|  | `POST /vendors/{id}/screening/complete · /return · /reject` | Desk Screened (gate: screening complete), return for correction, or reject with a reason |
|  | `/settings/vendor-document-requirements · /settings/skill-tags · /settings/tiers` | Admin-maintained lists (D-26); tiers start empty until O-09 is decided |
| Documents | `GET /settings/templates · GET · PUT /settings/templates/{code} · POST /settings/templates/{code}/preview` | Document templates with `{{field}}` merge fields: read a version, save a new version (unknown fields refused), preview as PDF with sample data (D-32) |
| Field audits | `GET /vendors/{id}/audits · POST /vendors/{id}/audits` | A vendor's audits, auditors, infrastructure result, pre-qualification and open CAPA; book the site visit (from Desk Screened or Location Flagged) or technical audit (from Pre-qualified or CAPA Requested). An auditor already booked that day gives 409 AUDITOR_DOUBLE_BOOKED unless `confirmDoubleBooking` (ST-10.1) |
|  | `GET /audits?from&to&mine · GET /audits/{id}` | Audit calendar; one audit with everything recorded and what still blocks the decision |
|  | `PUT /audits/{id}/location · /gps · POST · DELETE /audits/{id}/photos` | Site visit: three address checks, GPS from the browser, time-stamped photos with position (FR-VO-05) |
|  | `PUT /audits/{id}/scores` | Infrastructure (site) or QMS (technical) checklist, each item 0 to 5, pass at 60% (D-35) |
|  | `PUT /audits/{id}/machines/{machineId} · POST · DELETE /audits/{id}/certificates · PUT /audits/{id}/sample-job` | Technical audit: each declared machine (present, precision, calibration), certificates with expiry, sample job measured against tolerances or an FAI report (FR-VO-09 to FR-VO-11) |
|  | `POST /audits/{id}/decision` | verify-location, flag-location, reject-location; approve-technical, request-capa (30 days), reject-vendor. Gates: site evidence complete; technical audit passed |
|  | `POST /vendors/{id}/prequalification/approve · /validation/reject` | Pre-qualify (gate: infrastructure passed) and store the PDF report with photos; reject during validation |
|  | `GET /vendors/me/visits` | Vendor sees booked visits (date, kind, agenda) and an open CAPA |
|  | `GET · POST /settings/audit-checklists/{kind} · PUT /…/{entryId}` | Infrastructure and QMS checklists, admin-maintained (D-35) |
| Vendor commercials | `GET /vendors/{id}/commercials · PUT /vendors/{id}/rate-card · POST /vendors/{id}/commercials/agree` | Rate card (hourly rates by machine type, material handling, capacity, payment terms) with benchmark against the same tier; rates only for `vendor:rates` (D-34) |
|  | `POST /vendors/{id}/agreements/send · /agreements/{agreementId}/decision · /agreements/{kind}/renew` | NDA, SLA, QAP and confidentiality policy from templates; Agreement on Hold until all four are verified (D-36) |
|  | `GET /vendors/me/onboarding · PUT /vendors/me/agreements/{agreementId}/signed-copy` | Vendor's progress, pilot status and agreements; attach a signed copy |
|  | `POST /vendors/{id}/activate` | Vendor ID (EFG-VND-0001), Active as a pilot vendor, `VendorApproved`, welcome email (D-35) |
| RFQs | `GET /rfqs/mine · POST /rfqs · GET · DELETE /rfqs/{id}` | Customer's RFQs; start a draft (gate: `customer-may-raise-rfq`, ST-08.3); read; delete a draft |
|  | `POST /rfqs/enquiries · GET /rfqs?status=&q=&mine= · GET /rfqs/customer-choices?q=` | Sales enquiry with a Lead Number at once, linked to a customer by GSTIN or email (D-43); back office list (drafts hidden); customers to link |
|  | `PUT /rfqs/{id}/details · /client · /customer · /engineer · GET /rfqs/engineers` | Title, requirements and optional PO (D-39); client details; link a customer; change the engineer (least-loaded at review) |
|  | `POST /rfqs/{id}/parts · PUT · DELETE /rfqs/{id}/parts/{partId} · POST /…/{partId}/revisions` | Parts with their files (2D, 3D, BOM, tolerance spec); edited in place before review, by revision with a change note after (ST-14.4) |
|  | `POST /rfqs/{id}/actions` | submit, verify-details, return-details, resubmit, details-corrected, withdraw, archive (workflow `enquiry`; gate `rfq-ready-for-review`) |
|  | `GET /rfqs/skill-tags · PUT /rfqs/{id}/parts/{partId}/review` | Engineering review per part: feasibility, DFM notes, required skills, description for vendors (D-45). Gate `rfq-parts-reviewed` |
|  | `GET · POST /rfqs/{id}/queries · POST /rfqs/{id}/queries/{queryId}/messages · /close · /reopen` | Query threads between factoryHub and the client, with attachments and rectangle mark-ups (D-46) |
|  | `GET /rfqs/{id}/files/{fileId}/pages · /pages/{n}/image · GET /rfqs/query-metrics` | Pages of a drawing for mark-ups; open, overdue and response-time figures |
| Anonymisation | `GET /rfqs/{id}/anonymisation` | Ref No., each current file and what was done with it, releases, what stops a release (staff only) |
|  | `GET /rfqs/{id}/anonymisation/sources/{fileId}/pages · /pages/{n}/image` | Page sizes and PNG previews of a PDF or image, for marking areas |
|  | `POST /…/sources/{fileId}/flatten · /cleaned · /exclude · DELETE /…/sources/{fileId}` | Server-made copy (title block and masks, D-41); engineer's cleaned copy; keep from vendors with a reason; start over (withdraws a release) |
|  | `POST /rfqs/{id}/anonymisation/release · /releases/{releaseId}/approve · /reject` | Checklist and release; second engineer approves or returns it. Gate `rfq-drawings-released` |
|  | `GET · PUT /settings/anonymisation` | Whether a second check is required (default on; changing it needs `masters:manage`) |
|  | `GET /rfqs/{id}/vendors · POST /rfqs/{id}/vendor-invites` | Shortlist by skills with verified machines, invites, quotes and downloads (staff only); send or re-send with a due date (D-47) |
|  | `PUT /rfqs/{id}/vendor-selections · POST /rfqs/{id}/no-quote` | Choose one vendor per part (`rfq:compare`); close as Not Quoted with a reason (D-48) |
| Vendor RFQs | `GET /vendor-rfqs · GET /vendor-rfqs/{ref}` | Vendor side, by Ref No. only: vendor descriptions and released anonymised files |
|  | `PUT /vendor-rfqs/{ref}/quote · POST /vendor-rfqs/{ref}/decline` | One quote per vendor, replaced until the due date (D-48); decline with a reason |
|  | `GET /vendor-rfqs/{ref}/files/{fileId}` | Download, stamped with the Vendor ID for PDF and images and logged (D-49) |
| Quotations | `GET /quotations` | Back-office list: the latest quotation of each enquiry, by status (or expired) and search |
|  | `GET · POST /rfqs/{id}/quotations · PUT · DELETE /rfqs/{id}/quotations/{qid}` | Costing sheet (staff, `quote:prepare`): start a version or revision from the chosen vendors' quotes, edit margins and terms, discard a draft |
|  | `POST /rfqs/{id}/quotations/{qid}/send · /approve · /return` | Send, or send for approval when a margin is below the threshold; approve (`quote:approve`, not the requester) or return with a note (D-53) |
|  | `POST /rfqs/{id}/quote-activities · /mark-lost` | Log a follow-up (moves to Follow-up); close as Lost with a reason from the list (D-56) |
|  | `GET /rfqs/{id}/client-quotations · POST …/{qid}/accept · /reject · /request-revision` | Customer side: prices, lead times and terms only; decisions on the latest sent version, no accept after expiry (D-55) |
|  | `GET · PUT /settings/quotation · GET · POST · PUT /settings/lost-reasons` | Default margin, approval threshold, validity, GST, reminder days and terms; lost reasons (`masters:manage`) |
| Orders | `POST /rfqs/{rfqId}/orders` | Place an order with the client's PO against the accepted quotation: customer (`rfq:raise`, optional PO file) or Sales (`order:confirm`, no file) (D-58) |
|  | `GET /orders · GET /orders/{id}` | Back office (`order:view`): list by status, search or RFQ; order with locked lines, vendor cost, vendor PO drafts and POs |
|  | `POST /orders/{id}/confirm · /return · /cancel` | Sales (`order:confirm`): confirm (note required when the PO value is flagged; issues the Order Number), return the PO with a reason, cancel with a reason |
|  | `POST /orders/{id}/accept · /vendor-pos · /vendor-pos/{vpoId}/answer` | Operations (`order:operate`): accept with handover notes, issue one vendor PO per vendor, answer a vendor's query (D-59, D-60) |
|  | `GET /my-orders · GET /my-orders/{id} · PUT /my-orders/{id}/po` | Customer side: prices and terms only, never vendor or cost; resubmit a returned PO |
| Vendor POs | `GET /vendor-pos · GET /vendor-pos/{poNumber} · POST …/acknowledge · /query` | Vendor side (`po:respond`), by PO Number and Ref No.: lines at the vendor's price, terms, acknowledge or raise a query |
|  | `GET /vendor-pos/{poNumber}/files/{fileId}` | Anonymised drawing of the PO, stamped with the Vendor ID for PDF and images and logged |
| Production | `GET · POST /vendor-pos/{poNumber}/production` | Vendor (`po:respond`): stages with planned and actual dates; report the next stage with a note and photo (D-61) |
|  | `GET /orders/{id}/production · PUT …/{vendorPoId}/plan · POST …/{vendorPoId}/correct` | Staff: plan against actual per vendor PO (`order:view`); change planned dates, correct a stage with a reason (`order:operate`) |
|  | `GET /my-orders/{id}/tracking · GET /settings/production-stages` | Client: stage names and done dates only; staff: the configured stages |
|  | `GET /vendor-production/due · GET /production/due` | Next stage of each open PO due within `days` (default 7) or late: vendor (own POs, Ref No. only) and staff (`order:view`), for the dashboards (D-62) |
| Quality | `GET /orders/{id}/quality · PUT …/qap · POST …/qap/send · POST …/inspections · POST …/documents · POST …/pack/send` | Staff: QAP, inspections, NCRs, QC documents of an order (`order:view`); write and send the QAP, open an inspection, add factoryHub's QC document, send the QC pack (`quality:manage`) (D-64 to D-66) |
|  | `GET /inspections · GET /inspections/inspectors · POST /inspections/{id}/schedule · /results` | Quality queue (`order:view`); schedule (Hub by default, production site with a reason) and record results per CTQ (`quality:manage`) |
|  | `POST /ncrs/{id}/disposition · POST /qc-documents/{id}/verify · /reject` | Quality (`quality:manage`): rework, reject or use as is; verify (no vendor identity in the client's copy) or reject a QC document |
|  | `GET /my-orders/{id}/quality · POST …/qap/approve · /qap/return · …/concessions/{ncrId}/accept · /refuse · …/pack/approve · /pack/return · GET …/documents/{documentId}` | Client: QAP, results, concessions and verified QC documents, never the vendor; decisions need `quality:approve` |
|  | `GET /vendor-pos/{poNumber}/quality · POST …/documents` | Vendor (`po:respond`): the approved QAP, its inspections and NCRs; add QC documents |
| Orders | `POST /orders · POST /orders/{id}/accept` | Create from PO; Operations takes ownership |
|  | `PATCH /vendor-pos/{id}/stage` | Vendor production updates |
| Quality | `PUT /orders/{id}/qap · POST /inspections/{id}/results` | QAP and hold-point results |
| Logistics | `GET /dispatches · GET /orders/{id}/dispatch · POST …/dispatch/shipment · …/shipment/tracking · …/shipment/delivery` | Staff: dispatch queue and an order's gate and shipment (`order:view`); book, track and deliver with proof of delivery (`logistics:manage`) (D-70) |
|  | `GET /my-orders/{id}/dispatch · POST …/dispatch/clearance · GET …/dispatch/pod/{podFileId}` | Client: gate in client terms, clearance (`dispatch:clear`), shipment status and ETA, proof of delivery; never partner, docket or vendor |
| Finance | `GET /orders/{id}/payments · POST …/receipts · …/receipts/{id}/void · …/payment-release · …/payment-request · …/costs · DELETE …/costs/{costId}` | Staff: payment position and receipts (`order:view`), margin (`finance:view`); receipts, release for dispatch, payment request and costs (`finance:manage`) (D-68) |
|  | `GET /finance/receivables · /finance/payables · POST /finance/payables/{vendorPoId}/invoice · /finance/invoices/{id}/reject · /paid` | Finance (`finance:view`, changes `finance:manage`): receivables and vendor payables (D-69) |
|  | `GET /my-orders/{id}/payments · GET /vendor-payments · GET /vendor-pos/{poNumber}/payment · POST …/invoice` | Client: receipts and outstanding amount; vendor (`po:respond`): its invoices, due dates and payments |
| Files | `POST /files/uploads · GET /files/uploads/{id}` | Start a resumable upload (purpose, name, type, size checked against the purpose); read its parts to resume |
|  | `POST /files/uploads/{id}/parts · /complete · DELETE /files/uploads/{id}` | Presigned URL per part with its SHA-256; complete (content type checked by magic bytes); abandon |
|  | `POST /files/{id}/download-url` | Five-minute download link, only for callers allowed to read the file's purpose; every link is logged |
| Workflow | `GET /tasks?view=open\|mine\|done · POST /tasks/{id}/take · /release` | Task inbox for the caller's permissions |
|  | `GET /workflows` | The status machines and actions, read-only |
|  | `GET /settings/number-formats` | Number formats from configuration with the last number issued and the next, read-only (staff) |
| Feedback | `POST /orders/{id}/feedback` | Post-delivery rating |

### Example: vendor submits a quote

```
PUT /api/v1/vendor-rfqs/EFG-REF-2026-00001/quote
Authorization: Bearer <vendor token>
Content-Type: application/json

{
  "remarks": "Price ex-works",
  "lines": [{ "partId": "01a2a963-238d-7471-b489-9cf7ab449586", "feasibility": "CAN_MAKE",
              "unitPrice": 1450.50, "leadTimeDays": 28, "remarks": "Seat face Ra 0.8 by grinding" }]
}

200 OK
{
  "refNo": "EFG-REF-2026-00001",
  "status": "QUOTED",
  "dueAt": "2027-01-01T18:29:00Z",
  "editable": true,
  "quote": { "submittedAt": "2026-12-25T11:12:40+05:30", "lines": [ ... ] }
}
```

PUT replaces the vendor's one quote, so sending it again is harmless and no Idempotency-Key is needed (D-48). Prices are per unit in INR excluding GST. Sample values. The response carries no customer name or ID: the vendor token can only ever see the eFactory Ref No.

## PostgreSQL holds the records, object storage holds the files

One PostgreSQL cluster with one schema per module. Drawings, CAD models, photos and signed agreements go to object storage, with originals and anonymised copies in separate buckets.

| Schema | Main tables |
| --- | --- |
| `iam` | user_account (with `password_hash`, `preferred_otp_channel`, failed-login count and lock, `totp_secret_enc` encrypted), user_role (user, role code from the catalogue), invitation, registration_link (token hash only), sign_in_challenge (OTP and TOTP steps), refresh_token (hash, family for reuse detection), recovery_code (hash). No role or permission tables: the catalogue lives in configuration |
| `customer` | customer (with customer_number, RM and engineer, payment terms, activation time), customer_contact, customer_address, kyc_requirement, kyc_document, needs_profile, assignment_history, agreement (NDA and MSA revisions: generated and signed file, status, validity dates), customer_status_history |
| `vendor` | vendor (with vendor_number, approval and activation times), vendor_contact, document_requirement, vendor_document, machine (with audit result and calibration), skill_tag, vendor_skill, tier, rate_card, rate_card_line, agreement (NDA, SLA, QAP, confidentiality revisions), scorecard, vendor_status_history |
| `field_audit` | checklist_item (infrastructure and QMS, admin-maintained), audit (site or technical: schedule, auditor, location checks, GPS, outcome, report file), audit_score, evidence_photo, machine_check, certificate, sample_job, measurement, capa |
| `rfq` | rfq (enquiry or RFQ: Lead Number, source, client details, linked customer, optional PO, engineer, Sales owner, review due), rfq_status_history, part, part_revision (with change note), revision_file (kind and file), part_review (feasibility, DFM notes, required skills, vendor description per part revision), query and query_message (threads with the client, attachments, mark-up rectangles) |
| `anon` | ref_number (one per RFQ, D-42), anonymised_file (per original: flattened, cleaned copy or excluded, with marked areas), release (checklist, files covered, preparer, second check), setting |
| `quote` | vendor_invite (per RFQ and vendor: due date, instructions, outdated, reminded, declined, closed), vendor_quote and vendor_quote_line (per part: feasibility, unit price INR excl. GST, lead days), part_selection (vendor chosen per part), vendor_download (append-only), quotation (number, revision, status, validity, totals, cost, lowest margin, approval, PDF file), quotation_line (vendor cost, material, inspection, margin, price, GST, lead time), activity (append-only follow-ups), lost_reason, lost_enquiry, setting |
| `orders` | sales_order, order_line, vendor_po, vendor_po_line, vendor_po_file (history in the audit log) |
| `quality` | qap, ctq_parameter, hold_point, inspection, inspection_measurement, ncr |
| `logistics` | shipment, tracking_event, proof_of_delivery |
| `finance` | credit_limit, receipt, vendor_payable, invoice_ref |
| `docs` | stored_file, file_access_log (append-only), document_template, document_template_version (numbered text versions), signature_request (once e-sign is chosen, O-12). Agreements belong to the module that signs them, such as `customer.agreement` |
| `wf` | task, transition_log (append-only), outbox. Definitions live in `workflows.yml`, not in tables; the owning module keeps the record's status column |
| `notify` | notification_template, message, user_preference |
| `audit_log` | audit_entry (append-only) |

### Conventions

| Topic | Rule |
| --- | --- |
| Keys | UUID v7 primary keys; business numbers (EFG-CLT-0031, ORD-0142, EF-R-2291) in their own unique columns from database sequences |
| Audit columns | `created_at`, `created_by`, `updated_at`, `updated_by`, `version` on every table; soft delete where records must be kept |
| Status history | Every status change is a row in a `*_status_history` table, so turnaround times can be reported |
| Row-level security | Policies filter rows by the caller's customer or vendor ID, a second safeguard behind the API checks |
| Money | `numeric(14,2)` with currency code; GST stored per line |
| Files | A `file` table holds bucket, key, checksum, size, type and classification (original, anonymised, KYC, photo, agreement) |
| Encryption | Disk and bucket encryption with KMS keys; bank details and PAN encrypted again at column level |
| Backups | Point-in-time recovery for 35 days; daily snapshot copied to a second region in India |
| Migrations | Versioned Flyway migrations in the repository, run by the deployment pipeline |

### Other stores

| Store | Holds |
| --- | --- |
| Redis | Sessions, OTPs, rate-limit counters, cached lookups (machine types, masters), short-lived locks |
| Object storage | Reached only through the `ObjectStorage` port in the documents module (S3 adapter today; an Azure Blob adapter if O-18 chooses Azure, D-23). Locally an S3-compatible RustFS container. Bucket `originals` (customer files, back office only), bucket `anonymised` (vendor-visible drawings), bucket `evidence` (audit and inspection photos), bucket `documents` (KYC, agreements, quotes, invoices) |
| Event queue | Domain events for notifications, ERP sync, scorecards, reporting (RabbitMQ, or Amazon SQS/SNS) |
| Search index | OpenSearch for the global search box across orders, leads, Ref Nos., customers and vendors (can wait until phase 2) |
| Reporting | Read replica for dashboards; a warehouse later if report volume grows |

## Status machines drive the workflow; events carry the side effects

The workflow engine holds each record's state and allowed transitions. A transition checks its gate (highlighted), writes history and emits an event.

### Order

Confirmed *→* Accepted *→* Vendor PO issued *→* In production *→* At hold point *→* Inspection passed *→* QC approved *→* Payment check *→* Dispatch cleared *→* In transit *→* Delivered *→* Completed

### Customer

Lead *→* KYC submitted *→* KYC verified *→* Profiled *→* Agreements signed *→* Active *→* First order *→* Active Verified Partner

In `workflows.yml`: Lead → KYC submitted → KYC verified → Profiled (needs profile saved) → Agreements pending (NDA and MSA sent) → Account active (Customer ID issued). RFQs need KYC verified, an active account and both agreements in force; an agreement that runs out pauses RFQs until its renewal is verified. A daily job opens a renewal task 30 days before an agreement ends and marks it Expired when it does.

### Vendor

Applied *→* Desk screened *→* Site visit *→* Location verified *→* Pre-qualified *→* Technical audit *→* Approved *→* Agreements signed *→* Active *→* Pilot order *→* Approved Active Vendor

### Domain events

Registration links and one-time codes are not events: they are emailed or texted straight after the transaction commits, never through the outbox, so no secret is stored in plain text.

| Event | From module | Who reacts |
| --- | --- | --- |
| `CustomerRegistered` | Customer | Reporting (onboarding funnel by source), Workflow (Lead follow-up) |
| `VendorApplied` | Vendor | Reporting, Workflow (vendor validation) |
| `CustomerKycApproved` | Customer | Notification, Workflow |
| `CustomerActivated` | Customer | ERP sync, Notification, Identity |
| `VendorLocationFlagged` | Field audit | Vendor, Notification |
| `VendorApproved` | Vendor | ERP sync, Identity, Notification |
| `RfqCreated` | RFQ & engineering | Workflow (assign engineer), Notification |
| `DrawingsReleased` | Anonymisation | RFQ (vendor invites), audit log |
| `VendorQuoteSubmitted` | Quotation | Workflow, Notification |
| `QuotationAccepted` | Quotation | Order, Notification |
| `OrderCreated` | Order | Finance, ERP sync, Notification |
| `InspectionFailed` | Quality | Order (rework), Vendor scorecard, Notification |
| `PaymentReceived` | Finance | Order (lifts dispatch hold) |
| `DispatchCleared` | Order | Logistics |
| `ShipmentDelivered` | Logistics | Order, Finance (vendor payable), Notification |
| `OrderCompleted` | Order | Customer and Vendor (status upgrade), Reporting, feedback request |

## Five sequence diagrams cover every gate in the process flows

Each diagram follows the steps in the approved process flows. Solid arrows are calls, dashed arrows are replies or asynchronous events. Shaded frames are alternative paths.

[Customer onboarding](#seq-customer) [Vendor onboarding](#seq-vendor) [RFQ to order](#seq-rfq) [Order execution](#seq-order) [Secure drawing access](#seq-files)

### Customer onboarding

Steps 1–9 of customer onboarding: KYC is the first gate, NDA and MSA the second; only then is the Customer ID issued and the account activated.

### Vendor onboarding

Steps 1–18 of vendor onboarding: three gates (documents, physical location, capability) before agreements, Vendor ID and a closely watched pilot order.

### RFQ to order

Steps 1–11 of the order flow: the anonymisation step stands between the customer's files and every vendor; the customer quote is built from the chosen vendor cost plus margin.

### Order execution

Steps 12–24: material moves only after inspection passes and payment is checked; vendor payment follows vendor terms, not customer receipt.

### Secure drawing access

How a vendor opens a drawing: the API checks the invite, issues a 5-minute link to the anonymised bucket only, watermarks it and logs the view.

## Security centres on keeping drawings and identities apart

| Control | How |
| --- | --- |
| Tenant isolation | Every token carries the customer or vendor ID; guards and database row-level security both filter on it |
| Field masking | Response serializers per audience: vendor DTOs have no customer fields, customer DTOs have no vendor fields |
| Drawing release | Only the anonymisation module can write to the anonymised bucket, after a completed checklist and a second-person check |
| Downloads | Presigned URLs valid for 5 minutes, watermarked with vendor ID and time, every view logged |
| Registration links | Random 256-bit token, only its SHA-256 hash stored; single-use; expiry set by Admin (proposed 24 h self-registration, 7 days invitation); resend makes earlier links invalid; rate-limited per email and IP |
| Sign-in | Password plus OTP for customers and vendors, sent by email or SMS as the user chooses; SMS and WhatsApp alerts only to a verified mobile number (FR-NT-04); two-factor (TOTP) for back office, mandatory for `FACTORY_HUB_SUPER_ADMIN`, `FACTORY_HUB_ADMIN` and `FACTORY_HUB_FINANCE`; account lock after repeated failures |
| Roles | Fixed catalogue in `roles.yml`, changed only through a reviewed pull request and deployment; each role lists allowed actions per resource and visible fields per audience DTO; the API refuses to start if a role assignment in the database names a code missing from the catalogue |
| Secrets | Kept in a secrets manager, rotated; none in code or images |
| Network | WAF and TLS 1.2+ at the edge; database, cache and queue in private subnets |
| Privacy law | Data stored in India; consent and retention rules for India's Digital Personal Data Protection Act, 2023 |
| Monitoring | OpenTelemetry traces and logs, alerts on failed logins, bulk downloads and permission errors |

## Deployed as containers on AWS Mumbai

Three environments (dev, staging, production), each built from the same pipeline. Other clouds work the same way; only the managed services change.

| Layer | Service |
| --- | --- |
| Front end | Static build on S3 behind CloudFront and AWS WAF |
| API and workers | Spring Boot Docker images (Eclipse Temurin JRE 21, built with Jib or Buildpacks) on ECS Fargate: API service (2+ tasks, auto-scaling), worker service for events and scheduled jobs from the same codebase with a different Spring profile |
| Database | Amazon RDS for PostgreSQL, Multi-AZ, read replica for reports |
| Cache | Amazon ElastiCache for Redis |
| Files | Amazon S3 with KMS encryption, versioning and lifecycle rules |
| Queue | Amazon SQS + SNS (or Amazon MQ for RabbitMQ) |
| Identity | Built into the API (Identity & access module); JWT signing key in AWS KMS, other secrets in AWS Secrets Manager; no separate identity service |
| CI/CD | GitHub Actions: Gradle build and tests (JUnit with PostgreSQL and Redis service containers), OpenAPI checks, image build, Flyway migrations, blue-green deploy |
| Observability | CloudWatch, plus Grafana dashboards; uptime target 99.5% |

## Decisions still open

Open technical decisions (ERP and CRM, e-sign provider, payment gateway, CAD viewer, email and SMS providers, GSTIN/PAN provider) and every decision already made are kept in the [eFactory decision log](eFactory%20decision%20log.md).

Based on the eFactory customer onboarding, vendor onboarding and end-to-end manufacturing process flows, and the platform requirements document.