# eFactory platform backlog: epics, stories and tasks

Dec 20, 2026 · @Anil

## How to read this backlog

The platform breaks down into 28 epics and 134 user stories across three releases. Every story traces back to a requirement ID in *eFactory manufacturing platform requirements* (20 Dec 2026) and to a backend module in *eFactory platform architecture* v1. The companion *eFactory requirements traceability matrix* gives the full mapping.

| Item | Format | Example | Meaning |
| --- | --- | --- | --- |
| Epic | EP-NN | EP-06 | One business capability, usually owned by one backend module |
| Story | ST-NN.n | ST-06.2 | One user-visible outcome, written as role, need and benefit, deliverable in one sprint |
| Task | ST-NN.n-Tk | ST-06.2-T3 | One piece of engineering work, numbered in the order listed in the story’s Tasks cell |
| Requirement | FR-xx-nn / NFR-nn | FR-CO-03 | ID from the requirements document |

Tasks carry a layer prefix: **DB** (schema and Flyway migration), **API** (Spring Boot controller, service, domain rule), **UI** (React screen or component), **INT** (external integration or event consumer), **QA** (automated tests). Every story’s done criteria also include OpenAPI spec updated, audit log entries written for record changes, and role permissions checked.

Story points are first-pass estimates on a 1, 2, 3, 5, 8, 13 scale, for sizing releases only; the team re-estimates in refinement.

| Release | Scope (from requirements section 11.2) | Epics |
| --- | --- | --- |
| Phase 1: core | Registration and KYC, back office review, RFQ with anonymisation, vendor quoting, customer quotation, order creation, basic tracking, notifications | EP-01 to EP-12, EP-14 to EP-20, EP-21 (basic), EP-28 (baseline) |
| Phase 2: operations | QAP, hold-point inspections, QC documents, payment gate, dispatch, logistics, delivery routing, feedback, field audit PWA | EP-10 (PWA), EP-21 (late alerts), EP-22 to EP-25 |
| Phase 3: scale | ERP/CRM two-way sync, e-signature, payment gateway, scorecard automation, analytics, WhatsApp | EP-13, EP-26, EP-27, e-sign and WhatsApp stories in EP-03 and EP-04 |

## Epic summary

Twenty-eight epics, grouped by process, each owned by one architecture module. Phase shows the release that delivers most of the epic; exceptions are noted.

| Epic | Name | Requirements | Module | Phase | Stories |
| --- | --- | --- | --- | --- | --- |
| EP-01 | Identity and access | FR-RBAC-01, NFR-02, NFR-13, FR-CO-01/01a and FR-VO-01/01a (own user management, role catalogue, links, invitations, OTP) | Identity & access | 1 | 8 |
| EP-02 | Workflow engine and task inbox | FR-WF-01, FR-WF-02, FR-NT-02, NFR-11 | Workflow engine | 1 | 4 |
| EP-03 | Documents, templates and e-signature | FR-DM-01 to FR-DM-05, NFR-03, NFR-06 | Documents & e-sign | 1 (e-sign: 3) | 6 |
| EP-04 | Notifications | FR-NT-01, FR-NT-03 | Notification | 1 (WhatsApp: 3) | 3 |
| EP-05 | Audit log and ID generation | FR-RBAC-02, NFR-09, section 8.5 | Reporting & audit log | 1 | 3 |
| EP-06 | Customer registration and KYC | FR-CO-01 to FR-CO-03, FR-SR-01 | Customer | 1 | 6 |
| EP-07 | Customer profile, assignment and payment terms | FR-CO-04 to FR-CO-06, FR-FN-01 | Customer, Finance | 1 | 4 |
| EP-08 | Customer agreements and activation | FR-CO-07 to FR-CO-09 | Customer, Documents | 1 | 5 |
| EP-09 | Vendor registration and desk screening | FR-VO-01 to FR-VO-03, FR-SR-01 | Vendor | 1 | 7 |
| EP-10 | Field audit: site visit, location and infrastructure | FR-VO-04 to FR-VO-08 | Field audit | 1 (PWA offline: 2) | 6 |
| EP-11 | Technical audit, QMS and sample job | FR-VO-09 to FR-VO-12 | Field audit, Vendor | 1 | 4 |
| EP-12 | Vendor commercials, agreements and activation | FR-VO-13 to FR-VO-18 | Vendor, Documents | 1 | 6 |
| EP-13 | Vendor scorecard | FR-VO-19 | Vendor | 3 | 3 |
| EP-14 | Leads and RFQ intake | FR-OR-01 to FR-OR-03, FR-CO-10 | RFQ & engineering | 1 | 5 |
| EP-15 | Anonymisation and drawing security | FR-OR-04, FR-CF-01 to FR-CF-06, NFR-03 | Anonymisation | 1 | 6 |
| EP-16 | Engineering review and queries | FR-OR-05, FR-CO-11, FR-CO-12 | RFQ & engineering | 1 | 3 |
| EP-17 | Vendor RFQ distribution and quoting | FR-OR-06, FR-OR-07 | RFQ & engineering, Quotation | 1 | 5 |
| EP-18 | Customer quotation and follow-up | FR-OR-08 to FR-OR-10, FR-CO-13, FR-CO-14, FR-FN-05 | Quotation | 1 | 5 |
| EP-19 | Order creation | FR-OR-11, FR-CO-15 | Order | 1 | 3 |
| EP-20 | Operations handover and vendor POs | FR-PS-12, FR-PS-13 | Order | 1 | 3 |
| EP-21 | Production tracking | FR-PS-25, FR-PS-26, FR-CO-17 | Production tracking | 1 (late alerts: 2) | 3 |
| EP-22 | QAP, hold-point inspection and QC documents | FR-CO-16, FR-PS-14, FR-PS-15, FR-CF-04 | Quality & inspection | 2 | 6 |
| EP-23 | Payments and finance | FR-PS-16, FR-PS-20, FR-FN-01 to FR-FN-05 | Finance & payments | 2 | 5 |
| EP-24 | Dispatch and logistics | FR-PS-17 to FR-PS-19, FR-PS-21, FR-WF-02 | Logistics, Order | 2 | 5 |
| EP-25 | Order closure, feedback and status upgrades | FR-PS-22 to FR-PS-24, FR-CO-18, FR-VO-18 | Order, Customer, Vendor | 2 | 4 |
| EP-26 | Dashboards and reports | Section 11.1 | Reporting & audit log | 3 (portal dashboards: 1) | 7 |
| EP-27 | External integrations | Section 9.2, FR-FN-04, NFR-12 | Integration adapters in owning modules | 3 (GSTIN/PAN: 1) | 7 |
| EP-28 | Platform, security and non-functional | NFR-01, NFR-04 to NFR-08, NFR-10 | All (infrastructure) | 1, hardening in 2 | 8 |

## Shared core epics

These five epics come first because every process story depends on login, status machines, files, notifications and the audit log.

### EP-01 Identity and access

Users of all three portals sign in safely and see only what their role and tenant allow.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-01.1 | As a new customer or vendor, I want to verify myself by an OTP sent to email or mobile, whichever I choose, so that eFactory knows my contact details are real | User picks email or SMS; 6-digit OTP sent to that channel; expires in 5 min; 5 wrong tries lock for 15 min; user can switch channel and resend; chosen channel saved as `preferred_otp_channel`; email marked verified by the registration link (ST-01.6), mobile marked verified only when the SMS OTP is used; a user who chose email OTP can verify the mobile later from the profile, and changing the mobile number clears its verification | DB: user, otp\_challenge tables · API: POST /auth/signup, /auth/otp, /auth/verify-otp · INT: SMS and email OTP senders · UI: sign-up and OTP screens with channel choice · QA: each channel, expiry, lockout, resend, channel switch | FR-CO-01, FR-VO-01, NFR-02 | 5 |
| ST-01.2 | As any user, I want to log in with password plus OTP and stay signed in safely so that my session is secure | OTP goes to the user's preferred channel (email or SMS), with an option on the login screen to use the other; preference editable in profile; 15-min JWT access token and refresh token; role and tenant ID in claims; session ends after configurable inactivity; logout revokes refresh token; refresh tokens rotate on use and are stored only as hashes; passwords hashed with Argon2id; account locks after repeated failures; forgot password sends a single-use emailed link | DB: refresh\_token, login\_attempt · API: POST /auth/token, refresh, logout, /auth/password-reset; JWT signing with KMS key · UI: login, forgot password · QA: token expiry, revoked and reused refresh, lockout, reset link reuse | NFR-02 | 8 |
| ST-01.3 | As the engineering team, I want the fixed role catalogue and its permissions defined in configuration so that sensitive fields such as customer name and vendor rates are hidden by role | `roles.yml` lists every role code from requirements section 2 with allowed actions per resource and visible fields per audience; loaded at start-up and validated (unknown codes stop start-up); hidden fields are absent from API responses, not just the UI; no in-app role editor; catalogue changes go through pull request review | DB: user\_role · API: role catalogue loader, method guards, field-mask serializer, GET /roles · QA: permission matrix test per role, masked fields per role | FR-RBAC-01 | 8 |
| ST-01.4 | As a customer or vendor super admin or admin, I want to add users to my company with a catalogue role so that my team can work in the portal | Invite by email (registration link, ST-01.6); super admins may grant any role of their company type, admins only the user role (`CUSTOMER_USER` or `VENDOR_USER`); the last super admin cannot be removed or demoted; users can be deactivated; users never see other companies; assignments audit-logged | DB: user\_role · API: POST /users, PUT /users/{id}/roles, PATCH /users/{id} · UI: team page in both portals · QA: grant rules, last-super-admin rule, tenant isolation | FR-RBAC-01, section 2 roles | 5 |
| ST-01.5 | As a back office user, I want two-factor sign-in so that customer drawings stay protected | 2FA (TOTP) for all back office roles, mandatory and not skippable for `FACTORY_HUB_SUPER_ADMIN`, `FACTORY_HUB_ADMIN` and `FACTORY_HUB_FINANCE`; TOTP secret encrypted at column level; recovery codes issued | API: POST /auth/totp enrol and verify · UI: 2FA setup · QA: those roles cannot log in without 2FA | NFR-02 | 3 |
| ST-01.6 | As a new customer or vendor, I want a registration link sent to my email so that I can sign up securely, on my own or from an invitation | Self-registration: user enters email, gets a link; the page answers the same whether or not the email exists. Link is single-use, token stored only as a hash, expiry Admin-set (24 h self, 7 days invitation); resend makes earlier links invalid; rate limits per email and IP; opening the link marks the email verified and returns pre-filled data; send, open and use are audit-logged | DB: registration\_link · API: POST /auth/registration-links, GET /auth/registration-links/{token} · INT: link email template · UI: “enter your email” page, link-expired page · QA: reuse, expiry, resend, enumeration, rate limit | FR-CO-01, FR-VO-01, NFR-13 | 5 |
| ST-01.7 | As Sales or Vendor Management, I want to invite a customer or vendor by email so that known prospects register with their details already filled in | Invite form: company name, contact name, email, optional mobile (and GSTIN for vendors); duplicate check before sending; only `FACTORY_HUB_SALES` may invite customers and only `FACTORY_HUB_VENDOR_MANAGER` may invite vendors (plus `FACTORY_HUB_SUPER_ADMIN` and `FACTORY_HUB_ADMIN`); the person who registers from the invitation gets `CUSTOMER_SUPER_ADMIN` or `VENDOR_SUPER_ADMIN`; status Sent, Opened, Registered, Expired, Cancelled; resend and cancel; on sign-up the Lead or application has source “Invited” and is linked to the inviter | DB: invitation · API: POST /invitations, GET /invitations, POST /invitations/{id}/resend, /cancel · INT: invitation email template · UI: invitations list and invite form in back office · QA: role check, duplicate block, status changes | FR-CO-01a, FR-VO-01a, NFR-13 | 5 |
| ST-01.8 | As a back office admin, I want to create eFactory staff accounts and assign their roles so that each person sees only what their job needs | `FACTORY_HUB_SUPER_ADMIN` and `FACTORY_HUB_ADMIN` add staff by email (registration link, ST-01.6) and assign one or more `FACTORY_HUB_*` roles; only a super admin may grant `FACTORY_HUB_SUPER_ADMIN` or `FACTORY_HUB_ADMIN`; first super admin created by a one-off bootstrap command at deployment; deactivation revokes sessions at once; all changes audit-logged | API: POST /users, PUT /users/{id}/roles, bootstrap command · UI: back office users screen · QA: grant rules, revoked sessions | FR-RBAC-01, NFR-02 | 5 |

### EP-02 Workflow engine and task inbox

Status machines, gates, approvals and SLAs live in configuration, so process changes do not need code changes.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-02.1 | As a System Admin, I want status machines defined as data so that statuses for customers, vendors, enquiries and orders follow the approved flows | Definitions for the four status lists in requirements 4.1, 5.1, 6.1 and 7.1 seeded; each transition names allowed role, required fields and reason rule; every transition writes a status history row | DB: workflow\_definition, workflow\_instance, transition\_log · API: transition service · UI: read-only definition viewer · QA: illegal transition rejected | FR-WF-01, NFR-11 | 8 |
| ST-02.2 | As the business, I want hard gates checked on every transition so that no step is skipped | Gates from FR-WF-02 implemented as named guard functions; failed gate returns problem+json with a stable code (for example KYC\_NOT\_VERIFIED); gate results logged | API: gate registry and guards · QA: one test per gate | FR-WF-02 | 5 |
| ST-02.3 | As an internal user, I want a task inbox with due dates so that I know what to do next and nothing goes overdue | Tasks created by workflow steps; due date from SLA config; overdue tasks escalate to manager and show red; filters by type and due date | DB: task · API: GET /tasks, complete, reassign · INT: scheduled escalation job · UI: inbox · QA: escalation timing | FR-NT-02 | 8 |
| ST-02.4 | As Management, I want approval levels by amount so that large credit limits, margins and quotes get the right sign-off | Admin sets thresholds per approval type; request routes to the matching approver; approve or reject with comment; result unblocks the workflow | DB: approval rules · API: approval service · UI: approval settings and approval task · QA: threshold boundaries | FR-CO-06, FR-OR-08, NFR-11 | 5 |

### EP-03 Documents, templates and e-signature

One store for every file, with versions, expiry tracking, templates and signing.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-03.1 | As any user, I want to upload large files reliably so that CAD models up to 200 MB arrive intact | POST /files/upload-urls returns a presigned URL; resumable multipart upload; checksum verified; file classified (original, anonymised, KYC, photo, agreement) and routed to the right bucket | DB: file table · API: upload-url, confirm · INT: S3 buckets and KMS · UI: upload component with progress and resume · QA: 200 MB upload, resume after drop | FR-DM-01, NFR-06 | 8 |
| ST-03.2 | As any user, I want time-limited download links so that files cannot be shared by URL | Download URLs expire in 5 minutes; access checked before issuing; every download logged | API: GET /files/{id}/download-url · QA: expired link refused | NFR-03 | 3 |
| ST-03.3 | As an engineer, I want versions of drawings and quotes kept so that each order can lock to a specific revision | New upload of the same part creates a revision; history shows who and when; orders reference revision IDs, not the latest | DB: part\_revision link to file · API: revision endpoints · UI: revision history panel · QA: order keeps its revision | FR-DM-02 | 5 |
| ST-03.4 | As a System Admin, I want document templates so that NDA, MSA, SLA, QAP, quotation and PO documents are generated with record data | Templates editable with merge fields; PDF generated server-side; template version stored with each generated document | DB: template · API: render service · UI: template editor · QA: merge fields filled | FR-DM-04 | 8 |
| ST-03.5 | As Vendor Management or Sales, I want expiry reminders so that agreements, certificates and calibrations never lapse unnoticed | Expiry date on agreements, certificates and machine calibration; reminder task and notification 30 days before; expired items flagged on the record | API: daily expiry job · UI: expiry list · QA: 30-day trigger | FR-DM-03 | 3 |
| ST-03.6 | As a customer or vendor, I want to sign agreements electronically so that onboarding does not wait for paper | Signature request sent through the chosen provider; webhook updates status; signed copy stored with version and validity dates. Phase 1 fallback: upload of a scanned signed copy, verified by back office | DB: signature\_request · INT: e-sign provider adapter and webhook · UI: sign status · QA: webhook signature check | FR-DM-05, FR-CO-07, FR-VO-14 | 8 |

Drawing preview (STEP, DWG, DXF, PDF) is in ST-14.3, where customers first need it.

### EP-04 Notifications

Every status change named in the process flows reaches the right people on the channels they chose.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-04.1 | As any user, I want email and SMS on status changes that affect me so that I can act quickly | Consumer reacts to domain events; message built from editable template; sent and failed messages logged; customer messages never contain vendor data and vendor messages never contain customer data; SMS only to a verified mobile, otherwise email and in-app; fake senders that log messages until providers are named | DB: notification\_template, message · INT: email and SMS channel interfaces with fake senders, real provider adapters once chosen, event consumer · UI: template editor · QA: one test per event, confidentiality check, no SMS to unverified mobile | FR-NT-01, FR-NT-04, FR-CF-02 | 8 |
| ST-04.2 | As a customer or vendor, I want to choose my notification channels so that I am reached the way I prefer | Preference per channel and per notification group; OTP and security messages cannot be switched off | DB: user\_preference · API: preferences endpoints · UI: settings page · QA: preference respected | FR-NT-03 | 3 |
| ST-04.3 | As a customer or vendor, I want WhatsApp notifications so that I see updates where I already work | WhatsApp Business templates approved; opt-in recorded; falls back to SMS on failure | INT: WhatsApp provider · QA: fallback | FR-NT-01 (phase 3) | 5 |

### EP-05 Audit log and ID generation

Every change is traceable for at least 8 years, and every business record gets its number from one generator.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-05.1 | As Management, I want every change to key records logged so that we can prove who did what | Create, update and delete on customer, vendor, drawing, quote, order and payment records write user, time, record, old and new value; table is append-only (no update or delete grant); retention 8 years | DB: audit\_entry, append-only grants · API: audit interceptor · QA: tamper attempt fails | FR-RBAC-02, NFR-09 | 5 |
| ST-05.2 | As a System Admin, I want to search the audit log so that I can answer audit and dispute questions | Filter by user, record, date and action; export to CSV; access limited to Admin and Management | API: GET /audit-entries · UI: audit log screen · QA: access control | FR-RBAC-02 | 3 |
| ST-05.3 | As a System Admin, I want configurable number formats so that Lead, Customer, Vendor, Ref, Quotation and Order numbers follow eFactory’s scheme | Formats per record type with prefix, year and padded sequence; Customer ID EFG-CLT-XXXX and Vendor ID EFG-VND-XXXX fixed; Ref No. contains no customer data; numbers unique and gap-tolerant under concurrency | DB: sequences · API: number service · UI: format settings · QA: concurrent generation | Section 8.5, NFR-11 | 5 |

## Customer onboarding epics

Three epics take a customer from sign-up to an active account with a Customer ID (steps 1–9). Steps 10–18 reuse the order lifecycle epics EP-14 to EP-25.

### EP-06 Customer registration and KYC

A prospect signs up, uploads KYC and is verified before anything else opens.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-06.1 | As a prospective customer, I want to sign up with my company details so that I can start working with eFactory | Form opens only from a valid registration link (ST-01.6) or invitation (ST-01.7); captures company name, contact person, phone, location, primary industry, with email fixed from the link and invited details pre-filled; Lead created with Lead Number and source (Self-registered or Invited, with inviter as owner); status Lead; Sales or the inviting RM notified | DB: customer, customer\_contact, lead (source, invited\_by) · API: POST /customers (link token required) · UI: sign-up page · QA: required fields, Lead Number format, no form without a valid link | FR-CO-01, FR-CO-01a | 5 |
| ST-06.2 | As Sales, I want duplicates detected at sign-up so that one company is not onboarded twice | Match on GSTIN, email and phone; exact match blocks with a “contact us” message; partial match flags the Lead for Sales review | API: duplicate check service · UI: duplicate flag on Lead · QA: each match rule | FR-CO-01 | 3 |
| ST-06.3 | As a customer admin, I want to upload KYC documents against a checklist so that I know what is still missing | Checklist: GSTIN, PAN, CIN, factory or office addresses, bank details; PDF, JPG or PNG up to an admin-set size; submit enabled only when mandatory items are present; status KYC Submitted | DB: kyc\_document · API: POST /customers/{id}/kyc-documents · UI: KYC page with checklist · QA: file type and size limits | FR-CO-02 | 5 |
| ST-06.4 | As a back office reviewer, I want GSTIN and PAN checked automatically so that I only review exceptions | GSTIN and PAN validated through the verification API (ST-27.1); legal name compared across GST, PAN and CIN; result and match score shown per document | INT: call verification adapter on submit · API: name-match rule · UI: verification badges · QA: mismatch case | FR-CO-03 | 3 |
| ST-06.5 | As a back office reviewer, I want to approve or reject each KYC document with a reason so that the customer can fix exactly what is wrong | Approve or reject per document; any rejection sets KYC Rejected and notifies the customer with reasons; customer re-uploads only rejected items; all approved sets KYC Verified and emits CustomerKycApproved | API: PATCH /customers/{id}/kyc · UI: review screen, resubmit view · QA: reject-resubmit-approve loop | FR-CO-03 | 5 |
| ST-06.6 | As Sales, I want to find a customer by typing part of its name, number or contact so that I don't scroll through the whole list | One search box on the Customers list matches company or legal name, Lead No., Customer ID, GSTIN, PAN, CIN, location, industry, contact name, email or mobile (digits only); case-insensitive, anywhere in the value; combines with the status filter; searches after a short pause; Escape clears; search and status kept in the address; bank details never searched; “No customers match …” when empty | API: `q` on GET /customers · UI: search box · QA: each field, mobile with spaces, wildcard characters taken literally, status combined | FR-SR-01 | 2 |

### EP-07 Customer profile, assignment and payment terms

Verified customers get a needs profile, a named RM and engineer, and agreed payment terms.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-07.1 | As Sales, I want the customer’s manufacturing needs as structured data so that we can route RFQs and match vendors | Fields: processes (CNC, VMC, turning, heavy fabrication, cutting, tooling, other), volume estimates, materials, typical tolerances; saving sets status Profiled | DB: needs\_profile · API: PUT /customers/{id}/needs-profile · UI: profile form · QA: validation | FR-CO-04 | 3 |
| ST-07.2 | As a Sales manager, I want an RM and a Technical Sales Engineer assigned to each customer so that every client has named contacts | Manual assignment or rule-based by industry, region and current load; both names shown on the customer dashboard; reassignment kept in history | DB: rm\_assignment · API: assign and auto-assign rules · UI: assignment panel, dashboard contact card · QA: rule selection | FR-CO-05 | 5 |
| ST-07.3 | As a customer admin, I want to accept standard payment terms so that I can start ordering without a credit check | Choice of advance or milestone terms; terms stored on the customer and used by the payment gate (ST-23.2) | DB: payment\_terms · API: terms endpoint · UI: terms step · QA: terms saved | FR-CO-06, FR-FN-01 | 2 |
| ST-07.4 | As Finance, I want to assess credit requests and set limits so that credit customers are approved at the right level | Customer requests credit; Finance records assessment, limit and days; approval routed by amount (ST-02.4); decision notified to customer | DB: credit\_limit · API: POST /customers/{id}/credit-requests, decision · UI: credit request and Finance review · QA: approval routing | FR-CO-06, FR-FN-01 | 5 |

### EP-08 Customer agreements and activation

NDA and MSA are signed, the Customer ID is issued and the portal opens for RFQs.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-08.1 | As Sales, I want NDA and MSA generated from templates so that agreements are consistent and fast | Mutual NDA and MSA filled with customer data from ST-03.4 templates; status Agreements Pending; customer sees both on the agreements page | API: generate agreements · UI: agreements page · QA: merge data correct | FR-CO-07, FR-DM-04 | 3 |
| ST-08.2 | As a customer admin, I want to sign NDA and MSA so that my drawings are legally protected | Signing through ST-03.6 (upload fallback in phase 1); signed copies stored with version and validity dates; expiry tracked | DB: agreement · API: agreement status · UI: sign action · QA: both required | FR-CO-07, FR-DM-05 | 3 |
| ST-08.3 | As the business, I want RFQs blocked until KYC, NDA and MSA are complete so that no drawing arrives without protection | POST /rfqs returns AGREEMENTS\_NOT\_SIGNED or KYC\_NOT\_VERIFIED when gates fail; portal hides New RFQ with an explanation | API: gate guard · UI: blocked state · QA: each gate | FR-CO-07, FR-WF-02 | 2 |
| ST-08.4 | As Sales, I want the Customer ID issued and the account activated so that the customer can work in the portal | Customer ID EFG-CLT-XXXX generated (ST-05.3); status Account Active; CustomerActivated event sent for ERP and CRM sync; welcome notification | API: activate action · INT: event to ERP adapter · QA: ID uniqueness, event emitted | FR-CO-08 | 3 |
| ST-08.5 | As a new customer, I want an onboarding guide so that I upload drawings correctly first time | Guide on drawing standards (STEP, DWG, DXF, PDF), RFQ creation and tracking; completion recorded per user; Sales sees completion | DB: training\_completion · UI: guide pages and checklist · QA: completion tracked | FR-CO-09 | 3 |

## Vendor onboarding and validation epics

Five epics hold a vendor at each failed gate (documents, location, capability, agreements, pilot) and keep scoring it after activation.

### EP-09 Vendor registration and desk screening

Vendors apply through the eFactory form and are desk-screened before anyone visits.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-09.1 | As a vendor, I want to register through a QR code, a public link or an invitation so that I can apply without the old Google Form | QR code and public link lead to the “enter your email” page (ST-01.6); the vendor form opens only from a valid registration link or invitation (ST-01.7), with email fixed and invited details pre-filled; captures company name, contact name, mobile, GSTIN (format and check character validated) and factory location; duplicates checked by GSTIN, email and phone; application has source (Self-registered or Invited, with inviter); status Applied; VendorApplied notification to Vendor Management | DB: vendor, vendor\_contact (source, invited\_by) · API: POST /vendor-applications (link token required) · UI: vendor form, QR generator in admin · QA: required fields, no form without a valid link, duplicate rules | FR-VO-01, FR-VO-01a | 5 |
| ST-09.6 | As a registered vendor, I want to complete my full application after signing in so that eFactory can screen me | Application form for PAN, Udyam MSME, factory address, bank details and contacts; saved as draft until submitted; machines from ST-09.2; submission runs the completeness check (ST-09.3) | DB: vendor application fields, vendor\_contact · API: PUT /vendors/{id}/application, submit · UI: application form · QA: draft and submit | FR-VO-01 | 5 |
| ST-09.2 | As a vendor, I want to list my machines so that eFactory knows my capability | Machine rows with type, make, model, quantity, bed size, precision; bulk add; editable until desk screening starts | DB: machine · API: machine endpoints · UI: machine list editor (mobile-friendly) · QA: bulk add | FR-VO-01 | 3 |
| ST-09.3 | As Vendor Management, I want incomplete applications caught automatically so that reviewers only see complete files | System checks mandatory fields and uploads; if incomplete, status Documents Incomplete and vendor gets the list of missing or wrong items; resubmission re-runs the check | API: completeness rule · UI: missing-items view for vendor · QA: loop until complete | FR-VO-02 | 3 |
| ST-09.4 | As a Vendor Management reviewer, I want GSTIN and PAN verified and capacity claims reviewed so that only real businesses go forward | GSTIN and PAN checked through ST-27.1; reviewer marks each machinery and capacity claim as accepted or queried; reject with reason possible | API: PATCH /vendors/{id}/screening · UI: desk screening screen · QA: reject path | FR-VO-03 | 5 |
| ST-09.5 | As a Vendor Management reviewer, I want to tag core skills and a preliminary tier so that later matching uses structured data | Skill tags from a master list; tier from admin-configured tiers; status Desk Screened | DB: skill\_tag, tier master · API: tagging · UI: tag picker, tier settings · QA: tier config change | FR-VO-03, NFR-11 | 3 |
| ST-09.7 | As Vendor Management, I want to find a vendor by typing part of its name, ID, GSTIN, city or contact so that I don't scroll through the whole list | One search box on the Vendors list matches company or legal name, Vendor ID, GSTIN, PAN, Udyam number, factory location, address, city, state, pincode, contact name, email or mobile (digits only); same behaviour as ST-06.6 | API: `q` on GET /vendors · UI: search box · QA: as ST-06.6 | FR-SR-01 | 2 |

### EP-10 Field audit: site visit, location and infrastructure

An auditor confirms on site that the factory exists, matches the documents and has the facilities claimed.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-10.1 | As Vendor Management, I want to schedule site visits and assign auditors so that audits happen on time | Pick date and auditor; vendor receives agenda and date; calendar view of upcoming audits; status Site Visit Scheduled | DB: audit · API: POST /vendors/{id}/audits · UI: scheduler, calendar · QA: double-booking warning | FR-VO-04 | 5 |
| ST-10.2 | As an auditor, I want a mobile location audit form with GPS and photos so that evidence is captured on the spot | Address checked against registration, electricity bill and factory licence; GPS captured automatically; photos time-stamped and stored in the evidence bucket; works on a 360 px phone | DB: audit\_checklist\_item, evidence\_photo · API: PATCH /audits/{id} · UI: location audit form · INT: browser geolocation, maps check · QA: GPS and photo metadata | FR-VO-05 | 8 |
| ST-10.3 | As an auditor, I want to flag, hold or reject a facility so that a bad site never moves forward | Outcomes Location Verified, Flagged (hold) or Rejected, each with reasons; VendorLocationFlagged event; vendor notified | API: outcome action · UI: outcome step · QA: each outcome | FR-VO-06 | 3 |
| ST-10.4 | As an auditor, I want an infrastructure checklist with scores so that facilities are compared consistently | Items for layout, floor space, power backup, material handling, safety; score and photo per item; checklist editable by Admin | DB: checklist template · UI: scored checklist · QA: score totals | FR-VO-07, NFR-11 | 5 |
| ST-10.5 | As Vendor Management, I want a pre-qualification report so that the decision to proceed is documented | PDF compiled from steps 3–7 data and photos; approving sets Pre-qualified and opens the technical audit | API: report render · UI: report preview and approve · QA: report contents | FR-VO-08 | 3 |
| ST-10.6 | As an auditor, I want the audit app to work offline so that poor factory signal does not lose my work | PWA installable; checklist answers and photos queued offline and synced when back online; conflict shown if the audit changed meanwhile | UI: service worker, IndexedDB queue · QA: airplane-mode test | NFR-08 (phase 2) | 8 |

### EP-11 Technical audit, QMS and sample job

Machines, people and quality systems are audited and proven on a sample job before approval.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-11.1 | As an auditor, I want to inspect each machine so that verified capability replaces claims | Per machine: make, model, precision limits, calibration status and due date; covers CNC turning, VMC, HMC, lathes, milling, EDM, fabrication, welding, surface and heat treatment; calibration due date feeds ST-03.5 | API: machine audit endpoints · UI: machine audit screen · QA: calibration reminder created | FR-VO-09 | 5 |
| ST-11.2 | As an auditor, I want to record workforce and QMS evidence so that quality capability is known | Operator skills, programmer capability, welding certifications (ASME, AWS), measuring instruments (CMM, gauges) with calibration, QC protocols; certificates uploaded with expiry | DB: qms checklist items · UI: QMS form · QA: expiry captured | FR-VO-10 | 5 |
| ST-11.3 | As Vendor Management, I want to issue a sample job or accept FAI reports so that capability is proven on real parts | Sample job record with drawing and tolerances; measured results entered against tolerances; pass or fail per characteristic; FAI upload as alternative | DB: sample\_job, measurement · UI: sample job and results · QA: out-of-tolerance marked | FR-VO-11 | 5 |
| ST-11.4 | As Vendor Management, I want to approve, request CAPA or reject so that only capable vendors proceed | Approve sets Technically Approved; CAPA sets CAPA Requested with a 30-day re-audit due date, reminder and task; reject closes with reason | DB: capa · API: decision action · INT: CAPA due-date job · UI: decision screen · QA: 30-day timer | FR-VO-12 | 5 |

### EP-12 Vendor commercials, agreements and activation

Rates are agreed, agreements are signed, the Vendor ID is issued and the vendor starts on a watched pilot job.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-12.1 | As Vendor Management, I want to record and benchmark rates so that we negotiate from data | Hourly rates by machine type, material handling cost, capacity commitment, payment terms; comparison against other vendors of the same tier and skill; status Commercials Agreed | DB: rate\_card · API: PUT /vendors/{id}/rate-card, benchmark query · UI: rate card and benchmark view · QA: rates hidden from Sales without permission | FR-VO-13, FR-RBAC-01 | 5 |
| ST-12.2 | As Vendor Management, I want NDA, SLA, QAP and confidentiality policy generated and signed so that the vendor is bound before seeing drawings | Four documents from templates; signing through ST-03.6; signed copies versioned; all signed sets Agreements Signed | API: generate and track · UI: vendor agreements page · QA: all four required | FR-VO-14 | 3 |
| ST-12.3 | As Vendor Management, I want unsigned agreements held with reminders so that nothing stalls silently | Status Agreement on Hold; reminders every 3 days (configurable); escalation task after 14 days | INT: reminder job · QA: reminder schedule | FR-VO-15 | 2 |
| ST-12.4 | As Vendor Management, I want the Vendor ID issued and capabilities mapped so that the vendor can be matched to RFQs | Vendor ID EFG-VND-XXXX; verified machines and capacity limits stored as matching data; VendorApproved event for ERP sync; status Active | API: activate action · INT: ERP vendor master event · QA: only verified machines used in matching | FR-VO-16 | 3 |
| ST-12.5 | As a vendor admin, I want portal access and training so that I can receive and quote on anonymous RFQs | Login activated; training on Ref No. drawings, quoting and QC report upload; completion recorded | UI: vendor guide · QA: completion tracked | FR-VO-17 | 2 |
| ST-12.6 | As Operations, I want new vendors limited to pilot jobs so that risk is controlled until they prove quality | Status Pilot Order; shortlist marks pilot vendors and allows only jobs flagged low-risk; upgrade to Approved Active Vendor handled in ST-25.4 | API: pilot rule in matching · UI: pilot badge · QA: high-risk job excludes pilot vendors | FR-VO-18, FR-WF-02 | 3 |

### EP-13 Vendor scorecard

Performance data feeds vendor selection and re-audits (phase 3).

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-13.1 | As Vendor Management, I want a scorecard computed from live events so that vendor performance is objective | On-time delivery, inspection pass rate, rejection and rework rate, quote response time, price competitiveness; updated from InspectionFailed, ShipmentDelivered, VendorQuoteSubmitted and feedback events | DB: scorecard · INT: event consumers · QA: metric formulas | FR-VO-19 | 8 |
| ST-13.2 | As a Back Office Engineer, I want scores shown in vendor shortlisting so that better vendors are picked first | Score column and sort in the shortlist (ST-17.1); weights configurable | API: shortlist ranking · UI: score column · QA: ranking order | FR-VO-19, FR-OR-06 | 3 |
| ST-13.3 | As Vendor Management, I want periodic re-audits triggered by score or time so that standards hold over time | Re-audit task created when score drops below threshold or the re-audit interval passes | INT: scheduled job · QA: trigger rules | FR-VO-19 | 3 |

## Pre-order to order confirmation epics

Six epics carry an enquiry from lead to confirmed order (order flow steps 1–11, customer flow steps 10–15). Anonymisation (EP-15) sits between every customer file and every vendor.

### EP-14 Leads and RFQ intake

New enquiries and portal RFQs arrive complete and reach the right engineer.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-14.1 | As Sales, I want to capture an enquiry from a new client so that no lead is lost | Capture company name, GST No., mobile, email, requirements, enquiry drawings and optional PO; Lead Number generated; status Lead Created | DB: lead · API: POST /leads · UI: lead form in back office · QA: Lead Number, optional PO | FR-OR-01 | 3 |
| ST-14.2 | As Sales, I want to verify client details and send them back if wrong so that engineering gets clean enquiries | Verify or mark Details Incomplete with reasons; client notified to correct; corrected enquiry returns to Sales | API: verify action · UI: verification panel · QA: loop | FR-OR-02 | 3 |
| ST-14.3 | As a customer, I want to create a multi-part RFQ with drawings, models, BOM and quantities so that I get one quote for a whole job | Parts with 2D drawing, 3D model, BOM, tolerance specs, material and quantity; browser preview of PDF, DXF and STEP (DWG per chosen viewer); RfqCreated event; gate ST-08.3 enforced | DB: rfq, part · API: POST /rfqs, GET /rfqs/{id} · UI: RFQ wizard, drawing viewer · INT: CAD viewer · QA: multi-part, preview per format | FR-CO-10, section 9.2 (CAD viewer) | 13 |
| ST-14.4 | As a customer, I want to revise an RFQ part so that changes are tracked rather than lost | New revision per part with change note; engineers notified; open vendor invites flagged as outdated | API: part revision endpoint · UI: revise action, history · QA: invites flagged | FR-CO-10, FR-DM-02 | 5 |
| ST-14.5 | As a Back Office Engineering lead, I want new RFQs routed to an engineer queue with a due time so that reviews start promptly | Assignment manual or round-robin by skill; due time from SLA; status In Back Office Review; task in engineer inbox | API: routing rule · UI: engineering queue · QA: SLA due time | FR-OR-03, FR-NT-02 | 3 |
| ST-14.6 | As a customer, I want to pick each part's material, grade and process from lists so that engineering and vendors get the same terms every time | Cascading drop-downs per configured field (Material: Metal / Non-metal → Ferrous / Non-ferrous → material → grade; Process: process → operation; Surface treatment, optional); options in `rfq-selections.yml`, not code; "Other (specify)" with text; required fields chosen to the last level before engineering (missing list); chosen material fills the part's material; read-only under Settings → RFQ selections; built (D-67) | DB: rfq.part\_revision.selections · API: GET /rfqs/part-selections, part input `selections` · UI: part form, Settings tab · QA: invalid code, Other without text, incomplete path blocks submit | FR-CO-10A | 3 |

### EP-15 Anonymisation and drawing security

No vendor sees anything that identifies the customer; no customer sees anything that identifies the vendor.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-15.1 | As a Back Office Engineer, I want an eFactory Ref No. assigned to each RFQ so that vendors work only by reference | Ref No. from ST-05.3 with no customer data in it; one Ref No. per RFQ, stable across revisions | DB: ref\_number · API: assign on review start · QA: format contains no customer fields | FR-OR-04 | 2 |
| ST-15.2 | As a Back Office Engineer, I want to produce anonymised copies with a re-title-block tool so that client names and logos are removed | Tool replaces the title block with the eFactory template and Ref No.; masks selected regions; anonymised file saved to the anonymised bucket and linked to the original | DB: anonymised\_drawing · API: anonymise service · UI: re-title-block and mask tool · QA: original untouched, link kept | FR-OR-04 | 13 |
| ST-15.3 | As an Engineering lead, I want a release checklist and second-person check so that nothing leaks by mistake | Engineer completes checklist (name, logo, address, part numbers, file metadata); second engineer approves when the setting is on; only then DrawingsReleased event fires | DB: release\_check · API: POST /rfqs/{id}/anonymised-drawings · UI: checklist and approval · QA: release blocked without check | FR-OR-04, FR-CF-03, FR-WF-02 | 5 |
| ST-15.4 | As the business, I want vendor access limited to anonymised files so that a bug cannot expose originals | Only the anonymisation module can write to the anonymised bucket; vendor tokens can read only that bucket and only for invited RFQs; vendor DTOs carry no customer fields; RLS by vendor ID | INT: bucket IAM policies · API: vendor serializers · DB: RLS policies · QA: penetration-style tests on vendor endpoints | FR-CF-01, NFR-01, NFR-03 | 8 |
| ST-15.5 | As the business, I want vendor downloads watermarked and logged so that leaks are traceable (built with EP-17, where vendors download: D-41, D-49) | Every vendor download of a PDF or image watermarked with vendor ID and date; CAD files logged only; every download logged; bulk download alert (20 in 10 minutes) | API: watermark service · UI: watermark overlay in viewer · QA: watermark present, log entry | FR-CF-05, NFR-03 | 5 |
| ST-15.6 | As the business, I want customer-facing data free of vendor details and no direct messages between the two so that identities stay apart | Customer screens, PDFs, notifications and tracking never show vendor name, location or contact; no messaging path between customer and vendor users | API: customer serializers · QA: automated scan of customer responses and templates for vendor fields | FR-CF-02, FR-CF-06 | 5 |

### EP-16 Engineering review and queries

Engineers record feasibility and resolve questions with the customer before vendors quote. Built in increment 6 (D-45, D-46): queries are between factoryHub and the customer only; mark-ups are rectangles on a drawing page.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-16.1 | As a Back Office Engineer, I want to record feasibility and DFM notes per part so that quoting starts from a clear view | Feasible, feasible with changes or not feasible per part; DFM comments; visible to Sales and the customer’s Technical Sales Engineer | DB: part feasibility fields · UI: review panel · QA: per-part record | FR-CO-11, FR-OR-05 | 3 |
| ST-16.2 | As an engineer or customer, I want threaded queries per RFQ and part with marked-up drawings so that questions are answered in one place | Thread per RFQ and per part; attachments and mark-ups; status Queries Open while any is open; Sales can coordinate on the customer’s behalf | DB: engineering\_query · API: POST /rfqs/{id}/queries · UI: query thread, mark-up tool · QA: open-query status | FR-CO-12, FR-OR-05 | 8 |
| ST-16.3 | As an Engineering lead, I want open and closed counts and response times so that slow queries are chased | Per RFQ and per engineer: open count, average and oldest response time; overdue highlighted | API: query metrics · UI: metrics widget · QA: time calculation | FR-CO-12 | 2 |

### EP-17 Vendor RFQ distribution and quoting

The right vendors get the anonymised RFQ, quote on it, and eFactory decides whether to quote the customer. Built in increment 6 (D-47, D-48) in the quotation module; until O-09 is decided the shortlist matches on skills and verified machines, without tiers.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-17.1 | As a Back Office Engineer, I want vendors shortlisted by capability so that only suitable vendors are invited | Match on process, material, size, tolerance, quantity against verified machines and tier; only Active or eligible pilot vendors; scorecard shown when available | API: matching query · UI: shortlist screen · QA: match rules, unapproved vendors excluded | FR-OR-06, FR-WF-02 | 8 |
| ST-17.2 | As a Back Office Engineer, I want to send the RFQ to several vendors with a due date so that quotes come back on time | Invites to selected vendors in one action; quote due date; only allowed after release (ST-15.3); status Sent to Vendors; reminder before due | DB: vendor\_invite · API: POST /rfqs/{id}/vendor-invites · QA: blocked before release | FR-OR-06 | 3 |
| ST-17.3 | As a vendor, I want my RFQ inbox by eFactory Ref No. so that I can see what to quote | List and detail by Ref No. only; anonymised drawings via ST-15.4; due date shown; no customer data anywhere | API: GET /vendor-rfqs · UI: vendor RFQ list and detail · QA: response contains no customer fields | FR-OR-06, FR-CF-01 | 5 |
| ST-17.4 | As a vendor, I want to submit a quote per part so that I can win the job | Price per unit per part (INR excl. GST), lead time in days, feasibility, remarks; one quote per vendor, replaced by PUT so repeats are harmless (D-48); editable until the due date; VendorQuoteSubmitted event | DB: vendor\_quote · API: PUT /vendor-rfqs/{ref}/quote · UI: quote form · QA: repeat submit, due-date lock | FR-OR-06 | 5 |
| ST-17.5 | As Sales and Engineering, I want vendor quotes side by side so that we pick a vendor or decide not to quote | Comparison of price, lead time and remarks per part; select vendor per part; or close as Not Quoted with reason and notify the client | API: comparison view, no-quote action · UI: comparison table · QA: no-quote notification | FR-OR-07 | 5 |

### EP-18 Customer quotation and follow-up

Sales prices the job, sends a protected quote, follows up and records the outcome. Built in increment 7 (D-52 to D-56) in the quotation module: interim Quotation Number `QTN-000001-R0`, default margin 15% with approval below 10% by Management or an admin (inside the quotation module rather than the generic ST-02.4 service), optional inspection cost per line (O-04 interim), PDF from the `CUSTOMER_QUOTATION` template without e-sign, follow-up task every 3 days and an expiry reminder 3 days before. Endpoints are under `/rfqs/{id}/quotations`, `/rfqs/{id}/client-quotations`, `/rfqs/{id}/quote-activities`, `/rfqs/{id}/mark-lost`, `/settings/quotation` and `/settings/lost-reasons`.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-18.1 | As Sales, I want the customer price built from vendor cost plus margin and costs so that quotes are consistent and profitable | Lines from selected vendor cost plus margin, material, inspection, logistics and GST; margin rules configurable; below-threshold margin routes to approval (ST-02.4) | DB: quotation, quotation\_line, approval · API: POST /quotations · UI: costing sheet · QA: margin calculation, approval trigger | FR-OR-08, FR-FN-05 | 8 |
| ST-18.2 | As Sales, I want a Quotation Number and PDF sent to the client so that the offer is formal | Quotation Number with revision suffix; PDF from template with price per part, lead time, logistics, terms and validity; no vendor cost or identity on it; status Quoted | API: POST /quotations/{id}/send · UI: preview and send · QA: PDF scanned for vendor data | FR-OR-08, FR-CO-13 | 5 |
| ST-18.3 | As a customer, I want to approve, reject or ask for a revision so that I control the decision | Actions on the portal; expired quotes cannot be approved; rejection sends to revise or archive; QuotationAccepted event | API: POST /quotations/{id}/approve, /revise, /reject · UI: quote detail · QA: validity enforced | FR-CO-14 | 5 |
| ST-18.4 | As Sales, I want follow-up tasks and a contact log so that no quote goes cold | Follow-up task scheduled at send; calls and emails logged; status Follow-up | API: follow-up endpoints · UI: activity log · QA: reminder fires | FR-OR-09 | 3 |
| ST-18.5 | As Sales, I want versioned revisions and lost reasons so that we learn why we lose | Revision creates a new version, old one superseded; unconfirmed enquiries archived as Lost or Archived with a reason from a list | API: revise, archive · UI: lost-reason picker · QA: version numbering | FR-OR-09, FR-OR-10 | 3 |

### EP-19 Order creation

A customer PO turns an approved quote into a locked order and wakes up Operations and Finance. Built in increment 8 (D-57 to D-59) in the order module: the customer places the order from the accepted quotation on the RFQ page (PO number, date, value, optional PO file) or Sales records an emailed PO on the lead; a PO more than 0.5% off the quotation total is flagged and needs a note to confirm, or is returned for correction. Confirming issues `ORD-000001`, locks prices, revisions, vendor and cost on the order lines, moves the enquiry to WON, publishes `OrderCreated` and tells the client, Operations, Management (Corporate, O-11 interim) and Finance. Endpoints: `POST /rfqs/{rfqId}/orders`, `/orders`, `/orders/{id}/confirm|return|cancel`, `/my-orders`.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-19.1 | As a customer, I want to upload or raise a PO against an approved quote so that the order starts | PO linked to quotation and revision; PO value checked against quote; mismatches flagged to Sales | API: POST /orders · UI: PO upload · QA: mismatch flag | FR-CO-15 | 3 |
| ST-19.2 | As Sales, I want the Order Number generated and price and specs locked so that nothing changes after confirmation | Order Number from ST-05.3; quoted prices and part revisions frozen on order lines; status Confirmed (enquiry Won); OrderCreated event | DB: sales\_order, order\_line · API: order creation service · QA: lock holds after later revisions | FR-OR-11, FR-DM-02 | 5 |
| ST-19.3 | As Operations and Finance, I want to be notified of new orders so that work starts at once | Notifications to client, Operations, Corporate and Finance; Operations acceptance task created | INT: OrderCreated consumers · QA: recipients | FR-OR-11 | 2 |

## Post-sales epics

Six epics cover order flow steps 12–24 and customer flow steps 16–18. Dispatch stays blocked until inspection passes, QC documents are approved, payment is checked and the customer clears it.

### EP-20 Operations handover and vendor POs

Operations takes ownership and sends each partner exactly what it needs. ST-20.1 and ST-20.2 built in increment 8 (D-59, D-60): acceptance task due in 1 day, escalated to an admin; one vendor PO `VPO-000001` per vendor with its own payment terms, due date from the quoted lead time, the current release's anonymised drawings for the ordered parts; the vendor acknowledges or raises a query within 2 days (reminder task to Vendor Management), downloads watermarked and logged. Endpoints: `/orders/{id}/accept`, `/orders/{id}/vendor-pos`, `/vendor-pos`. ST-20.3 waits for O-06. Not built yet: cancelling or amending a vendor PO.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-20.1 | As Operations, I want to accept an order from Sales with handover notes so that ownership is clear | Accept action records owner, time and notes; status Accepted by Operations; unaccepted orders escalate after the configured time | API: POST /orders/{id}/accept · UI: handover screen · INT: escalation job · QA: escalation | FR-PS-12 | 3 |
| ST-20.2 | As Operations, I want to issue a vendor PO with approved drawings and specs so that production starts on the right revision | Vendor PO with lines, due date and terms; anonymised drawings of the locked revisions attached; vendor sees it by Ref No.; status Vendor PO Issued | DB: vendor\_po, vendor\_po\_line · API: vendor PO endpoints · UI: PO builder, vendor PO view · QA: no customer data on vendor PO | FR-PS-13, FR-CF-01 | 5 |
| ST-20.3 | As Operations, I want instructions sent to the raw material vendor, logistics partner and TPIA so that each partner works from its own view | Separate instruction records per partner type; each partner sees only its own scope; no pricing for logistics or TPIA | API: partner instruction endpoints · UI: partner views · QA: role-scoped visibility | FR-PS-13 | 5 |

### EP-21 Production tracking

Vendors report progress; customers see the same stages without the vendor’s identity. ST-21.1, ST-21.2 and the planned-against-actual part of ST-21.3 built in increment 9 (D-61) in the production module: stages fixed in configuration and listed under Settings → Production stages; vendor reports in order with a note and photo; first update moves the order to In production; Operations edits planned dates and corrects a stage with a reason; client stepper without vendor data. Endpoints: `/vendor-pos/{poNumber}/production`, `/orders/{id}/production`, `/my-orders/{id}/tracking`, `/settings/production-stages`. Late alerts and tasks (ST-21.3) stay in phase 2.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-21.1 | As a vendor, I want to update production stages from my phone so that eFactory knows where my job is | Stages: material received, machining started, hold point reached, finished, ready for pick-up; optional photo and note; status In Production | DB: stage\_plan, stage\_update · API: PATCH /vendor-pos/{id}/stage · UI: mobile stage update · QA: stage order enforced | FR-PS-25 | 5 |
| ST-21.2 | As a customer, I want to track my order by stage so that I can plan around it | Same stages on the customer portal; vendor name, location and photos with identifying content hidden | API: customer tracking endpoint · UI: order tracking stepper · QA: no vendor data | FR-PS-25, FR-CO-17, FR-CF-02 | 3 |
| ST-21.3 | As Operations, I want planned versus actual dates and late alerts so that delays are caught early | Planned date per stage from vendor PO; actual from updates; late stage creates an alert and a task (phase 2) | API: lateness job · UI: Gantt-style stage view · QA: alert timing | FR-PS-26 | 5 |

### EP-22 QAP, hold-point inspection and QC documents

Quality is agreed up front, inspected at hold points (at the eFactory Hub by default) and documented before dispatch. ST-22.1 to ST-22.6 built in increment 11 (D-64 to D-66) in the quality module, ahead of the rest of phase 2: QAP per order approved by the client; hold-point stages gated on the approved QAP and on the previous hold point being cleared; inspections scheduled and recorded per CTQ (no field PWA yet: the back-office form works on a tablet); NCRs with rework, reject or client concession; QC documents verified and approved as a pack. TPIA results are entered by Quality until O-06 is decided.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-22.1 | As Quality, I want to author a QAP per order so that CTQ parameters and hold points are explicit | QAP with CTQ parameters, hold points (raw, semi-finished, finished), inspection criteria and location (Hub or TPIA) | DB: qap, ctq\_parameter, hold\_point · API: PUT /orders/{id}/qap · UI: QAP editor · QA: required fields | FR-CO-16 | 5 |
| ST-22.2 | As a customer, I want to review and approve the QAP so that inspection matches my expectations | Approve or comment on the portal; approval recorded with user and time; production hold points depend on approved QAP | API: approve action · UI: QAP review · QA: approval required before first hold point | FR-CO-16 | 3 |
| ST-22.3 | As Quality, I want hold-point inspections scheduled at the Hub by default so that inspection is independent | Inspection created per hold point; default location eFactory Hub; vendor-site inspection requires a recorded justification; inspector assigned | DB: inspection · API: schedule endpoint · UI: inspection schedule · QA: justification required | FR-PS-14, FR-CF-04 | 5 |
| ST-22.4 | As an inspector, I want to record results against CTQ parameters so that pass or fail is evidence-based | Measurements per CTQ with tolerance check; photos and measurement report upload; result Passed or Failed; works on the field PWA | DB: inspection\_measurement · API: POST /inspections/{id}/results · UI: results form · QA: out-of-tolerance fails | FR-PS-14 | 5 |
| ST-22.5 | As Quality, I want failed inspections to open rework or NCR tasks so that problems are closed out | Failure creates NCR with disposition (rework, reject, use-as-is with approval); InspectionFailed event; re-inspection required after rework | DB: ncr · API: NCR workflow · UI: NCR screen · QA: re-inspection loop | FR-PS-14 | 5 |
| ST-22.6 | As Quality and the customer, I want QC documents verified and approved so that parts ship with complete records | Quality verifies inspection reports, material test certificates and FAI; customer approves on the portal; status QC Docs Approved | API: QC doc review and approve · UI: QC document pack view · QA: approval gate | FR-PS-15 | 5 |

### EP-23 Payments and finance

Customer money gates dispatch; vendor payments follow vendor terms. ST-23.1 to ST-23.4 built in increment 12 (D-68, D-69) in the finance module: receipts entered by Finance (gateway and bank feed wait for ST-27.4 and O-16), payment status per order (paid, part paid, awaiting payment, or released for dispatch by Finance with a reason, the interim for O-05), payment request on dispatch clearance, other costs and margin per order (Finance and Management only), vendor invoices and payables due by the PO's terms from the later of invoice date and inspection pass. Not built: ST-23.5 credit exposure (needs O-05 and O-08); allocation of one receipt across several orders (one receipt, one order for now).

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-23.1 | As Finance, I want to record customer receipts against orders so that payment status is always current | Receipt with amount, date, reference and allocation to orders; PaymentReceived event; manual entry in phase 1, gateway and bank feed via ST-27.4 | DB: receipt · API: POST /payments · UI: receipt entry · QA: allocation totals | FR-FN-02 | 5 |
| ST-23.2 | As Operations, I want a payment check before material is lifted so that we never ship unpaid work | Check against terms: advance, milestone, or available credit limit and days; if not met, status Awaiting Payment, dispatch held and client notified | API: GET /orders/{id}/payment-status, gate rule · UI: payment status on order · QA: each terms type | FR-PS-16, FR-FN-02 | 5 |
| ST-23.3 | As Finance, I want vendor payables scheduled by vendor terms so that vendors are paid on time, independent of customer receipt | Payable created on vendor invoice plus inspection pass; due date from vendor terms; not linked to customer receipt | DB: vendor\_payable · API: payable schedule · UI: payables list · QA: due date calculation | FR-PS-20, FR-FN-03 | 5 |
| ST-23.4 | As Finance and Management, I want margin per order so that profitability is visible | Margin = customer price minus vendor, material, inspection and logistics cost; shown per order and customer; restricted by role | API: margin calculation · UI: margin panel · QA: formula | FR-FN-05 | 3 |
| ST-23.5 | As Finance, I want credit exposure tracked so that customers stay within their limit | Open receivables against limit; warning at 80%, block of new orders at 100% unless approved | API: exposure service · UI: exposure view · QA: thresholds | FR-FN-01 | 3 |

### EP-24 Dispatch and logistics

Goods leave only when every gate is green, then are tracked to delivery. ST-24.1 to ST-24.5 built in increment 12 (D-70) in the logistics module: client dispatch clearance, the dispatch gate (quality, payment, clearance) listed on the order, one shipment per order booked by Logistics with partner by name, ETA with a 3-day buffer and scope routing (delivery by factoryHub, or collection from the hub pick-up point), tracking and proof of delivery (files, recipient, GRN) entered by hand, order statuses Dispatched and Delivered, `OrderDelivered` event. E-way bill generation (ST-27.6) and the tracking webhook (ST-27.5) remain integrations; the e-way bill number is entered by hand.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-24.1 | As a customer, I want to give dispatch clearance on the portal so that goods move when I am ready | Clearance action records user and time; DispatchCleared event | API: POST /orders/{id}/dispatch-clearance · UI: clearance button · QA: recorded user | FR-PS-17 | 2 |
| ST-24.2 | As the business, I want dispatch blocked until all gates pass so that nothing ships early | Dispatch requires inspection passed, QC docs approved, payment check met and customer clearance; missing items listed on the order | API: dispatch gate guard · UI: gate checklist · QA: each missing gate blocks | FR-WF-02, FR-FN-02 | 3 |
| ST-24.3 | As a logistics coordinator, I want to book the logistics partner and show an ETA so that the customer knows when to expect parts | Shipment request; ETA shown to client including 2–3 day inspection buffer; e-way bill and delivery documents generated where needed | DB: shipment · API: POST /orders/{id}/shipments · INT: logistics adapter (ST-27.5), e-way bill (ST-27.6) · UI: shipment screen · QA: ETA buffer | FR-PS-18 | 5 |
| ST-24.4 | As Operations, I want delivery routed by scope so that goods go to the right place | eFactory scope: deliver to client works; client scope: deliver to Hub pick-up point and notify the client to collect | API: routing rule · UI: scope on order · QA: both routes | FR-PS-19 | 3 |
| ST-24.5 | As Operations and the customer, I want transit tracked and proof of delivery captured so that delivery is certain | Tracking events shown; pending delivery notifies the client; proof of delivery with signature, photo and GRN; ShipmentDelivered event; status Delivered | DB: tracking\_event, proof\_of\_delivery · INT: tracking webhook · UI: tracking timeline, POD capture · QA: POD required | FR-PS-21 | 5 |

### EP-25 Order closure, feedback and status upgrades

Orders close with feedback, and first orders upgrade both customer and vendor.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-25.1 | As Operations, I want to mark an order completed so that records and ERP stay in step | Completion after delivery; status Completed; OrderCompleted event; ERP sync | API: complete action · INT: ERP event · QA: event emitted | FR-PS-22 | 2 |
| ST-25.2 | As a customer, I want to give feedback after delivery so that eFactory hears how the job went | Feedback request sent on completion; rating 1–5 plus comments; status Feedback Received; feeds vendor scorecard | DB: feedback · API: POST /orders/{id}/feedback · UI: feedback form · QA: one per order | FR-PS-23, FR-CO-18 | 3 |
| ST-25.3 | As Quality, I want low ratings to open complaint tickets so that dissatisfaction is handled | Rating at or below a set threshold opens a complaint ticket with owner and SLA | DB: complaint · API: ticket workflow · UI: complaints list · QA: threshold | FR-PS-23 | 3 |
| ST-25.4 | As the business, I want first successful orders to upgrade customer and vendor status so that both move to full partnership | On first completed order: customer becomes Active Verified Partner with recurring RFQ access; vendor becomes Approved Active Vendor and leaves pilot limits, provided its hold-point inspection passed | INT: OrderCompleted consumers in Customer and Vendor modules · QA: upgrade only on first order | FR-PS-24, FR-CO-18, FR-VO-18 | 3 |

## Reporting, integration and platform epics

Three epics cover dashboards, external systems and the non-functional baseline. The portal dashboards, the GSTIN/PAN adapter and the platform baseline are needed in phase 1; the rest follows in phases 2 and 3.

### EP-26 Dashboards and reports

Each audience in requirements section 11.1 gets its own view, built on the reporting read replica. Phase 1 portal dashboards built in increment 10 (D-62): customer (open RFQs, quotations to decide with validity, orders with their current stage, contacts), vendor (RFQs to quote by due date, POs to acknowledge, production stages due or late) and the back-office home (open tasks, overdue first; enquiries, quotations and orders by status; production stages due), composed from the modules' own lists. Invoices and payments wait for EP-23; the full operations board (ST-26.5) for EP-22 and EP-24.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-26.1 | As a customer, I want a dashboard of my RFQs, quotes, orders and documents so that I see everything in one place | Open RFQs, quotes awaiting action, orders by stage, documents, invoices, RM and engineer contacts (phase 1) | API: customer summary endpoint · UI: customer dashboard · QA: tenant isolation | Section 11.1 | 5 |
| ST-26.2 | As a vendor, I want a dashboard of RFQs to quote, POs, due dates and payments so that I plan my work | Open RFQs by due date, vendor POs, upcoming stages, payments due (phase 1) | API: vendor summary endpoint · UI: vendor dashboard · QA: tenant isolation | Section 11.1 | 5 |
| ST-26.3 | As Sales and Management, I want a sales pipeline report so that we manage conversion | Leads, RFQs, quotes sent, win rate, quote turnaround, lost reasons; filters by period, RM, industry | DB: reporting views · UI: pipeline report · QA: figures match source | Section 11.1 | 5 |
| ST-26.4 | As Sales and Vendor Management, I want an onboarding funnel so that stuck customers and vendors are visible | Count at each status, time per stage from status history, rejection reasons; split by source (self-registered or invited) with invitation conversion rate | DB: status history views · UI: funnel chart · QA: stage times | Section 11.1 | 5 |
| ST-26.5 | As Operations, I want an operations board so that late and held orders stand out | Orders by status, late stages, hold-point results, dispatch holds with reason | UI: board view · QA: filters | Section 11.1 | 5 |
| ST-26.6 | As Quality and Management, I want a quality report so that recurring problems are found | Pass rate, NCRs, rework, complaints by vendor and part | UI: quality report · QA: figures | Section 11.1 | 3 |
| ST-26.7 | As Finance and Management, I want a finance report so that cash and margin are under control | Receivables, credit exposure, vendor payables, margin per order and customer; export to Excel | UI: finance report · QA: role restriction | Section 11.1, FR-FN-05 | 5 |

The vendor scorecard report is ST-13.1.

### EP-27 External integrations

Adapters connect the platform to statutory, financial and partner systems; each adapter lives in the module that owns the data.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-27.1 | As a reviewer, I want GSTIN and PAN verified through a government-backed API so that fake tax IDs are caught | Adapter returns validity, legal name and status; timeouts and retries handled; result cached; phase 1. Until the provider is chosen a fake verifier (format, GSTIN check digit, fixed test results) stands in | INT: verification provider adapter (fake now, real provider later) · QA: provider down path | Section 9.2, FR-CO-03, FR-VO-03 | 5 |
| ST-27.2 | As Finance, I want customers, vendors, orders, POs and invoices synced with the ERP so that accounting has one source | Two-way sync of masters and documents from domain events; GST invoices and credit notes raised in ERP; sync errors queued for retry and shown to Admin | INT: ERP adapter (product to be decided) · QA: idempotent sync | Section 9.2, FR-CO-08, FR-VO-16, FR-PS-22, FR-FN-04 | 13 |
| ST-27.3 | As Sales, I want leads and account history synced with the CRM so that Sales keeps working in one tool | Two-way sync of leads, follow-ups and accounts, or built-in CRM if eFactory decides so | INT: CRM adapter · QA: conflict handling | Section 9.2 | 8 |
| ST-27.4 | As Finance, I want payments from the gateway and bank feed applied automatically so that receipts and payouts need less manual work | Gateway payment links for customers; bank feed matched to orders; vendor payouts initiated from payables; webhooks verified by signature | INT: payment gateway adapter, webhook · QA: signature check, reconciliation | Section 9.2, FR-FN-02, FR-FN-03 | 8 |
| ST-27.5 | As a logistics coordinator, I want pick-ups booked and tracked through the partner’s API so that ETA and proof of delivery update automatically | Booking, tracking events, ETA and POD via partner API and webhook | INT: logistics adapter · QA: webhook replay | Section 9.2, FR-PS-18, FR-PS-21 | 8 |
| ST-27.6 | As Finance, I want e-invoices and e-way bills generated so that statutory documents are compliant | E-invoice IRN and e-way bill from the GST portal or via ERP; numbers stored on the order | INT: GST portal adapter · QA: sandbox test | Section 9.2, FR-FN-04 | 5 |
| ST-27.7 | As an integration partner, I want an authenticated API and signed webhooks so that I can react to eFactory events | Public REST API with OAuth2 client credentials; outbound status webhooks signed and retried with back-off | API: webhook subscriptions · INT: delivery worker · QA: retry and signature | NFR-12 | 5 |

### EP-28 Platform, security and non-functional

The baseline that makes the platform safe, fast and recoverable, built in phase 1 and hardened in phase 2.

| Story | User story | Acceptance criteria | Tasks | Req | Pts |
| --- | --- | --- | --- | --- | --- |
| ST-28.1 | As the engineering team, I want dev, staging and production environments built from one pipeline so that releases are repeatable | Infrastructure as code on AWS ap-south-1; GitHub Actions runs tests, OpenAPI checks, image build, migrations and blue-green deploy | INT: IaC, ECS Fargate, RDS, S3, SQS · QA: pipeline gates | Architecture: deployment | 13 |
| ST-28.2 | As the business, I want data encrypted in transit and at rest so that drawings and bank details are protected | TLS 1.2+ at the edge; AES-256 on disks and buckets with KMS; bank details and PAN encrypted at column level; secrets in a secrets manager | INT: KMS, WAF, secrets manager · DB: column encryption · QA: config checks | NFR-01 | 5 |
| ST-28.3 | As the business, I want row-level security by tenant so that a coding error cannot leak another company’s data (built in increment 10, D-63) | RLS policies on customer and vendor scoped tables keyed on the caller’s tenant claim; tests prove cross-tenant reads return nothing | DB: RLS policies · QA: cross-tenant test suite | NFR-01, FR-CF-01 | 8 |
| ST-28.4 | As the business, I want backups and tested restores so that we recover within targets | Point-in-time recovery for 35 days; daily snapshot copied to a second Indian region; restore drill shows RPO under 24 h and RTO under 4 h | INT: RDS PITR, snapshot copy · QA: quarterly restore drill | NFR-10 | 5 |
| ST-28.5 | As Operations IT, I want monitoring and alerts so that outages and attacks are seen at once | OpenTelemetry traces and logs; alerts on failed logins, bulk downloads, permission errors and uptime below 99.5% | INT: CloudWatch, Grafana · QA: alert fire test | NFR-05, architecture: security | 5 |
| ST-28.6 | As the business, I want performance proven at target volumes so that growth does not need a redesign | Pages under 3 s at normal load; load test with 1,000 customers, 500 vendors and 5,000 active orders | QA: load test scripts and report | NFR-06, NFR-07 | 5 |
| ST-28.7 | As a data protection officer, I want consent and retention rules applied so that we comply with the DPDP Act 2023 | Consent captured at sign-up; retention periods per record type; data hosted in India; data principal requests handled | DB: consent records · API: retention job · UI: privacy notice · QA: retention job | NFR-04 | 5 |
| ST-28.8 | As any user, I want the app to work on phone, tablet and desktop and be ready for Hindi so that field users can use it | Layouts from 360 px; tables become cards under 600 px; 44 px touch targets; all strings in i18n keys | UI: responsive component library, i18n setup · QA: viewport tests | NFR-08 | 5 |

NFR-11 (configurability) is met by ST-02.1, ST-02.4, ST-03.4, ST-05.3 and ST-10.4. NFR-09 (audit log retention) is met by ST-05.1.

## Dependencies and open questions

Shared core and onboarding come first: no RFQ can be created before a customer is active (EP-08), and no vendor can quote before it is active (EP-12).

| Story or epic | Depends on | Why |
| --- | --- | --- |
| All epics | EP-01, EP-02, EP-05, ST-28.1 | Login, status machines, audit log and environments are used everywhere |
| EP-06, EP-09 | ST-27.1 | KYC and desk screening call the GSTIN/PAN adapter |
| ST-08.2, ST-12.2 | ST-03.6 | Signing; phase 1 uses scanned-copy upload until the e-sign provider is chosen |
| EP-17 | EP-12, EP-15 | Only active vendors, and only after drawings are released |
| EP-11, EP-12 in phase 1 | ST-10.2 | Audits are recorded on mobile web in phase 1; the offline PWA (ST-10.6) arrives in phase 2 |
| EP-24 | EP-22, EP-23 | The dispatch gate needs inspection, QC approval and payment status |
| EP-13, ST-25.4 | EP-22, EP-24, ST-25.2 | Scorecard and upgrades react to inspection, delivery and feedback events |

Open questions that block or change specific stories are listed, with the stories they affect, in the [eFactory decision log](eFactory%20decision%20log.md).
