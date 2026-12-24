# eFactory decision log



Dec 21, 2026 · @Anil



## How to use this log



This is the single place where product and technical decisions are recorded. The requirements, architecture and backlog describe the result of each decision; this log records the choice itself, when it was made, by whom, and which documents it changed. When a decision is made:



1. Move it from **Open decisions** to **Decisions made**, with the next D-number.

2. Update the documents listed in its row, and note them in the "Changed" column.

3. Keep CLAUDE.md's one-line summary in step.



Decisions marked *interim* hold until the open decision they point to is closed.



## Decisions made



| ID | Date | Decision | Options considered | Decided by | Changed |

| --- | --- | --- | --- | --- | --- |

| D-01 | 2026-12-21 | Backend is Java 21 + Spring Boot (modular monolith with Spring Modulith), not NestJS | NestJS (TypeScript end to end); Java Spring Boot | Anil | Architecture (stack, module internals, libraries, deployment, CI); backlog task prefix; CLAUDE.md |

| D-02 | 2026-12-21 | Customers and vendors register either by self-registration or by invitation from eFactory staff; both routes start with a single-use registration link sent by email | Self-registration only (public form); invitation only | Anil | Requirements FR-CO-01, FR-CO-01a, FR-VO-01, FR-VO-01a, NFR-13, roles table, onboarding funnel report; architecture (endpoints, iam tables, events, security); backlog ST-01.6, ST-01.7, ST-06.1, ST-09.1; matrix |

| D-03 | 2026-12-21 | The user chooses whether their OTP goes to email or mobile, at sign-up and at every login, and can change the preference | Email link replaces email OTP; email and mobile OTP both required | Anil | Requirements FR-CO-01, FR-VO-01, NFR-02; architecture (auth endpoints, `preferred_otp_channel`); backlog ST-01.1, ST-01.2; matrix |

| D-04 | 2026-12-21 | Identity is eFactory's own user management, with no external identity provider. Roles are a static catalogue in configuration (`roles.yml`), not editable in the app. Named roles: `FACTORY_HUB_SUPER_ADMIN`, `FACTORY_HUB_ADMIN`, `VENDOR_SUPER_ADMIN`, `VENDOR_ADMIN`, `CUSTOMER_SUPER_ADMIN`, `CUSTOMER_ADMIN`; further codes are proposed (see O-13) | Amazon Cognito; Keycloak; own user management | Anil | Requirements section 2, FR-RBAC-01, NFR-02; architecture (security, auth, iam schema, endpoints, deployment); backlog ST-01.2 to ST-01.5, ST-01.7, new ST-01.8; matrix; code `roles.yml` |

| D-05 | 2026-12-21 | SMS and WhatsApp messages go only to a mobile number verified by OTP; until then, email and in-app | Send to any mobile on record | Anil | Requirements FR-NT-04; architecture (security); backlog ST-01.1, ST-04.1; matrix |

| D-06 | 2026-12-21 | *Interim:* email and SMS use fake senders that log messages instead of sending them, until eFactory names the providers (O-14) | Pick a provider now | Anil | Requirements 9.2; architecture (open decisions); backlog ST-04.1; code (Notification module fakes, `local` profile only); README |

| D-07 | 2026-12-21 | *Interim:* GSTIN/PAN verification uses a fake verifier in the code (real format and GSTIN check-character checks, fixed test results) until a provider is chosen (O-15) | Pick a provider now | Anil | Requirements 9.2; architecture (open decisions); backlog ST-27.1; code (`shared.verification`, `local` profile only); README test numbers |

| D-08 | 2026-12-21 | The field audit schema is `field_audit`, not `audit`, so it cannot be confused with the change log schema `audit_log` | Keep `audit` | Anil | Architecture (module, database); matrix (gap 2 closed, table names); code (first migration, tests) |

| D-09 | 2026-12-21 | Decisions are kept in this single log; other documents point here instead of keeping their own lists | Separate lists in requirements, architecture and backlog | Anil | This log; requirements 11.3; architecture "Decisions still open"; backlog open questions; matrix gaps; CLAUDE.md |

| D-10 | 2026-12-21 | Local development uses the existing shared Postgres 16 container `alpineslate-postgres-1` (own role and databases `factoryhub`, `factoryhub_test`) and a project Redis container on port 6380 | Project-owned Postgres container | Anil | README; `docker/`; CLAUDE.md |

| D-11 | 2026-12-21 | Versions at scaffold: Spring Boot 4.2 (3.x no longer offered), Spring Modulith 2.2, React 19, Vite 8, TypeScript 7, Gradle 9.3 | Spring Boot 3 and React 18 as first drafted | Claude Code at scaffold, for review | Architecture; CLAUDE.md; README |

| D-12 | 2026-12-21 | The Order module's schema is `orders`, because ORDER is a reserved SQL word | `order` (needs quoting everywhere); `sales` | Claude Code at scaffold, for review | Architecture; matrix table names; code |

| D-13 | 2026-12-21 | Integration tests run against the local `factoryhub_test` database and Redis, not Testcontainers, for now; CI will use PostgreSQL and Redis service containers | Testcontainers | Claude Code at scaffold, for review | Architecture (testing, CI); README |

| D-14 | 2026-12-21 | Password rule: at least 12 characters (at most 128), no forced character mix, common passwords and passwords containing the user's email name rejected | Shorter minimum with character classes | Anil (on recommendation) | Requirements NFR-02; code (`factoryhub.iam.password.*`) |

| D-15 | 2026-12-21 | Login lockout: 5 failed passwords lock the account for 15 minutes, the same rule as for OTPs | No lockout; longer lock | Anil (on recommendation) | Requirements NFR-02; backlog ST-01.2; code (`factoryhub.iam.lockout.*`) |

| D-16 | 2026-12-21 | Registration links expire after 24 hours (self-registration) and 7 days (invitation); password reset links after 1 hour. All Admin-configurable | As proposed in NFR-13 | Anil (on recommendation) | Requirements NFR-13; code (`factoryhub.iam.links.*`) |

| D-17 | 2026-12-21 | Vendor registration is split like the customer flow: registration creates the account and basic company details (company, contact, mobile, GSTIN, factory location; status Applied); the full application (PAN, Udyam, bank details, contacts, machines) follows in the next increment | Full vendor form at registration | Anil (on recommendation) | Requirements FR-VO-01; backlog ST-09.1, new ST-09.6 |

| D-18 | 2026-12-21 | *Interim* for O-07: Lead Numbers use the configurable format `LEAD-%06d` (for example LEAD-000001) until eFactory sets the format; only the setting changes later | Wait for O-07 | Anil (on recommendation) | Code (`factoryhub.numbering.*`); backlog ST-05.3 |

| D-19 | 2026-12-21 | First implementation increment: login, self-registration and invitation for customers and vendors, staff accounts with two-factor, plus the audit log and number generation they need (ST-05.1, ST-05.3, ST-01.1 to ST-01.3, ST-01.5 to ST-01.8, ST-06.1, ST-06.2, ST-09.1) | — | Anil | Backlog; code |

| D-20 | 2026-12-21 | Sign-in details chosen while building D-19, for review: link tokens travel in request bodies, never URLs, and the page removes them from the address bar; the refresh token is a rotating HttpOnly, SameSite=Strict cookie scoped to `/api/v1/auth` (idle 8 hours, at most 7 days); access tokens are revoked at once on logout, role change, deactivation and password reset; opening the emailed link proves the email, so the OTP at sign-up verifies the chosen channel; an invitation with the same mobile or GSTIN as an existing company is refused, a similar name is allowed with a warning; the first System Admin is created at start-up from `factoryhub.iam.bootstrap.super-admin-email` | Token in the URL path; refresh token in browser storage; separate email verification step | Claude, for review | Architecture (endpoints, iam tables, events); README |

| D-21 | 2026-12-21 | The application is called factoryHub in everything users see (screens, emails, SMS, authenticator entry). The web app follows the look of `docs/factoryHubMockScreen.html`: teal `#02343F` and cream `#F0EDCC`, Inter and Space Grotesk, sidebar layout. Code package names (`com.efactory.hub`) and the requirement documents are unchanged for now | Keep eFactory | Anil | Frontend theme and layout; user-facing text in backend messages; CLAUDE.md |

| D-22 | 2026-12-22 | Second implementation increment, "onboarding review": status machines, hard gates and task inbox (ST-02.1 to ST-02.3); large resumable uploads and time-limited download links (ST-03.1, ST-03.2); customer KYC upload, GSTIN/PAN check and per-document review (ST-06.3 to ST-06.5); full vendor application, machines, completeness check, desk screening, skills and tier (ST-09.2 to ST-09.6); customer and vendor admins manage their team (ST-01.4). NDA/MSA (EP-08) and field audits wait for O-03 and O-12 | — | Anil | Backlog; code |

| D-23 | 2026-12-22 | Files are stored through a storage port in the Documents module. The first adapter speaks the S3 API: Amazon S3 on AWS and an S3-compatible container locally. If O-18 chooses Azure, an Azure Blob adapter (SAS URLs) is added behind the same port; nothing else changes. Locally the container is RustFS, because MinIO (agreed first) no longer publishes public container images | MinIO locally (agreed, then not available); local disk | Anil (MinIO), Claude Code (RustFS substitute, for review) | Architecture (storage, deployment); `docker/compose.yaml`; README |

| D-24 | 2026-12-22 | Default customer KYC checklist: GST certificate, PAN card, certificate of incorporation, cancelled cheque or bank letter, all mandatory. Back office admins can change the list (add, rename, make optional, retire) | Fixed list in code | Anil (on recommendation) | Requirements FR-CO-02; code (`customer.kyc_requirement`) |

| D-25 | 2026-12-22 | The full vendor application takes its fields from FR-VO-01: PAN, Udyam MSME number, factory address, machinery list (type, make, model, quantity, bed size, precision), bank details and further contacts, plus document uploads | — | Anil | Requirements FR-VO-01, FR-VO-02; code |

| D-26 | 2026-12-22 | Workflow details chosen while building D-22, for review: status machines are defined in reviewed configuration (`workflows.yml`, like `roles.yml`) as named actions with who may perform them, whether a reason is required, the gates that must pass and the task each opens; each record keeps its own status column and history, and the engine logs every action in `wf.transition_log`; tasks close by themselves when the record moves on, and overdue tasks are escalated by email to a configured role; a vendor can be rejected at desk screening (status Rejected, which 5.1 lists only after the site visit); KYC and vendor document checklists, skill tags and machining tiers are lists back office admins maintain in the app. No tiers are preset (O-09); skill tags start with the processes in FR-CO-04 | Status machines in code; generic workflow instances table | Claude Code, for review | Architecture (workflow, endpoints, tables); code |

| D-27 | 2026-12-22 | File rules chosen while building D-22, for review: uploads go straight from the browser to storage in parts of 8 MB, each part checked with SHA-256, and can resume after a dropped connection; the server checks the size and the file's first bytes against its declared type before accepting it; KYC and vendor documents accept PDF, JPG and PNG up to 20 MB (configurable per purpose); download links last 5 minutes and every link issued is logged | Upload through the API; longer download links | Claude Code, for review | Requirements FR-CO-02, NFR-03, NFR-06; code (`factoryhub.files.*`) |

| D-28 | 2026-12-22 | Third implementation increment, "customer activation": customer needs profile (ST-07.1), RM and Technical Sales Engineer assignment (ST-07.2), standard payment terms (ST-07.3), document templates and server-side PDFs (ST-03.4), NDA and MSA generated, signed and verified (ST-08.1, ST-08.2), the RFQ gate (ST-08.3), Customer ID and activation (ST-08.4) and agreement expiry reminders (ST-03.5). Credit requests (ST-07.4) wait for O-08, e-signature for O-12, ERP/CRM sync for O-01; the onboarding guide (ST-08.5) comes later | Vendor field audit (EP-10) first | Anil (on recommendation) | Backlog; code |
| D-29 | 2026-12-22 | Closes O-03: NDA and MSA must be signed and verified before a customer's first RFQ (the customer flow and the hard gate in CLAUDE.md); a lead cannot get a quote first | Before the first order (order flow) | Anil (on recommendation) | Requirements 11.3, FR-CO-07, FR-WF-02; gate `customer-may-raise-rfq` |
| D-30 | 2026-12-22 | Customer ID format `EFG-CLT-0001` (four digits, as in FR-CO-08), issued at activation from its own sequence; interim like the Lead Number until O-07 settles all formats | `FH-CLT-` prefix | Anil (on recommendation) | `factoryhub.numbering.formats.CUSTOMER` |
| D-31 | 2026-12-22 | Until an e-sign provider is chosen (O-12), agreements are signed by the phase 1 fallback: the customer downloads the generated PDF, uploads a signed scan, and Sales verifies it and sets the validity dates (default three years, configurable) or rejects it with a reason. NDA and MSA templates start as clearly marked placeholders that admins replace with the legal text in Settings; each save is a new template version and every generated document records the version it used | Wait for a provider | Anil (on recommendation) | Requirements FR-CO-07, FR-DM-04, FR-DM-05; code |
| D-32 | 2026-12-22 | Details chosen while building D-28, for review: templates are plain text with `{{field}}` merge fields and `#` headings, rendered to PDF on the server with Apache PDFBox; a template may use only the merge fields its kind offers; automatic assignment picks the active Sales and Technical Sales user with the fewest customers in progress (industry and region rules come when that data exists); payment terms are a choice between Advance and Milestone, kept on the customer and chosen by the customer admin before activation; activation needs KYC verified, the needs profile saved, RM and engineer assigned, payment terms chosen and both agreements verified; an agreement 30 days from expiry opens a renewal task and emails the RM, and an expired agreement closes the RFQ gate until a renewed one is verified | Rich-text templates; HTML-to-PDF | Claude Code, for review | Architecture; code |
| D-33 | 2026-12-22 | Fourth implementation increment, "vendor validation": site visit scheduling with a double-booking warning (ST-10.1), location audit on mobile web with GPS and photos (ST-10.2), verified, flagged or rejected outcomes (ST-10.3), scored infrastructure checklist (ST-10.4), pre-qualification report PDF (ST-10.5), machine audit with calibration due dates (ST-11.1), workforce and QMS checklist with certificates and expiry (ST-11.2), sample job or FAI with measured results (ST-11.3), approve, CAPA with 30-day re-audit or reject (ST-11.4), rate card and benchmark (ST-12.1), NDA, SLA, QAP and confidentiality policy (ST-12.2), unsigned agreements held with reminders (ST-12.3), Vendor ID and verified capabilities (ST-12.4), portal access and the pilot rule (ST-12.6). Deferred: offline audit app (ST-10.6, phase 2), vendor training guide (ST-12.5), ERP vendor master (O-01) | RFQ intake and anonymisation first (EP-14 to EP-16) | Anil (on recommendation) | Backlog EP-10 to EP-12 |
| D-34 | 2026-12-22 | Audits are done by the proposed `FACTORY_HUB_AUDITOR` role and by Vendor Management, with a new permission `vendor:audit`; deciding outcomes after the visit (pre-qualification, technical approval, commercials, agreements, activation) needs a new `vendor:manage`; seeing rate cards and benchmarks needs a new `vendor:rates` (Vendor Management, admins, Finance and Management; not Sales). The auditor records the location outcome on site (verified, flagged with a hold, or rejected) | Only Vendor Management decides outcomes | Anil (on recommendation) | `roles.yml`; FR-VO-04 to FR-VO-06, ST-12.1 |
| D-35 | 2026-12-22 | Vendor ID format `EFG-VND-0001` as FR-VO-16 states, issued at activation from its own sequence (interim like D-30 until O-07). Infrastructure and QMS checklists are admin-maintained lists in Settings; each item is scored 0 to 5 and a checklist passes at 60% of the possible score (`factoryhub.field-audit.pass-mark-percent`). A new vendor is a pilot vendor: until it reaches Approved Active Vendor it may hold at most 1 live job, and only a job marked low-risk (`factoryhub.vendor.pilot.max-live-jobs`) | Score 1 to 10; pass mark per item | Anil (on recommendation) | FR-VO-07, FR-VO-10, FR-VO-16, FR-VO-18 |
| D-36 | 2026-12-22 | Details chosen while building D-33, for review: the four vendor agreements follow the customer pattern of D-31 and D-32 (placeholder templates, signed-copy upload, validity dates, 30-day renewal task, expiry); sending them puts the vendor in Agreement on Hold until all four are verified, with an email reminder to the vendor every 3 days (`factoryhub.vendor.agreements.reminder-every`) and a task that escalates to admins after 14 days; a CAPA gives the vendor 30 days, with a reminder 7 days before; calibration and certificate due dates open a task 30 days before; the benchmark compares each machine type's hourly rate with the rate cards of other vendors in the same preliminary tier (minimum, median, maximum, count). Photos are kept in the evidence bucket; GPS is what the auditor's browser reports, with its accuracy | Hold only after a deadline; no tier filter | Anil (on recommendation) | FR-VO-11 to FR-VO-15 |
| D-37 | 2026-12-23 | Customers and Vendors lists get one free-text search box (FR-SR-01). Matching is case-insensitive "contains" on the listed fields in the database (no search engine or full-text index), combined with the status filter, at most 100 characters, with `%` and `_` taken literally. Mobile numbers match on 4 or more typed digits. Bank details are never searched. Search and status are kept in the page address | Typed-ahead filtering in the browser only; PostgreSQL full-text or trigram index (revisit if lists grow past a few thousand rows) | Anil | Requirements 8.7; ST-06.6, ST-09.7; GET /customers, GET /vendors |
| D-38 | 2026-12-24 | Verify location is refused while any of the three location checks (address on GST certificate, electricity bill, factory licence) says "Does not match"; the auditor flags the location or rejects the vendor instead. Flag and reject are not gated | Allow verify with a note | Anil | Field audit gate `vendor-site-audit-complete`; VendorValidationTests |
| D-39 | 2026-12-24 | Closes O-02: a PO is optional at enquiry (number and file may be added on the RFQ) and still required when the customer confirms an order (ST-19.1) | PO only after quote approval | Anil (on recommendation) | Requirements 11.3; ST-14.1; RFQ details API |
| D-40 | 2026-12-24 | Closes O-17 for now: drawings are previewed in the browser with open-source tools only. PDF, JPG and PNG by the browser itself; DXF with dxf-viewer; STEP with occt-import-js and three.js, both loaded only when a preview is opened; DWG is download-only. Revisit if engineers need DWG preview or measuring tools | Licensed viewer for STEP and DWG | Anil (on recommendation) | Architecture (frontend); FilePreview component |
| D-41 | 2026-12-24 | Anonymisation (EP-15): for PDF, JPG and PNG the server makes the vendor copy itself, rendering each page at 150 dpi (at most 40 pages), painting masked areas white and replacing the title block with factoryHub's block (Ref No., part label, sheet), so no text layer or file properties survive; for DWG, DXF, STEP and other files the engineer uploads a cleaned copy, which the server files under a Ref-based name. Every file on the parts' current revisions must be anonymised or marked not for vendors with a reason (a 2D drawing cannot be). The engineer confirms a five-item checklist (name and logo, address and contacts, part numbers, title block, metadata); a second engineer then checks the release (on by default, admins can turn it off in Settings; the preparer can never check their own). The gate `rfq-drawings-released` passes only while the latest release covers exactly the current files; a part revision makes it out of date, and any change to an anonymised file after release withdraws it. Watermarking vendor downloads (ST-15.5) moves to EP-17, where vendors download | Engineers upload every copy by hand; automatic redaction by text search; second check always on | Anil (on recommendation) | Requirements 11.3; backlog EP-15; architecture (anonymisation module, `anon` schema, buckets); code |
| D-42 | 2026-12-24 | Interim Ref No. format `EFG-REF-YYYY-NNNNN` (year in India time, own sequence, no customer data), assigned when the RFQ enters back office review and kept across revisions (part of O-07, which stays open for Quotation and Order numbers) | Ref No. at release; per-revision Ref No. | Anil (on recommendation) | `factoryhub.numbering.formats.REF`; architecture |
| D-43 | 2026-12-24 | Enquiry flow (EP-14): every enquiry gets a Lead Number (LEAD sequence; portal RFQs at submit). A customer's RFQ goes straight to back office review once its parts are complete (title, and per part quantity, material and a 2D drawing). A Sales enquiry waits at Lead Created until its client is a customer allowed to raise RFQs: it is linked automatically by GSTIN or contact email when created and when the client registers, or by hand. Entering review sets a 2-day review SLA, makes the customer's RM the Sales owner and assigns the least-loaded engineer (Engineer role first; skill matching later). In review, parts change only by a new revision with a change note. New permissions `rfq:raise`, `rfq:view`, `rfq:intake`, `rfq:engineer`, `rfq:assign` | Manual engineer assignment only; enquiries without a Lead Number until verified | Anil (on recommendation) | Requirements 11.3; backlog EP-14; architecture (rfq module, endpoints); roles.yml; workflows.yml (`enquiry`) |


## Open decisions



| ID | Question | Options | Affects | Raised in |

| --- | --- | --- | --- | --- |

| O-01 | Which ERP and CRM does eFactory use today, or should the platform include its own CRM? | Existing ERP/CRM adapters; built-in CRM | ST-27.2, ST-27.3, ST-08.4, ST-12.4 | Requirements 11.3; architecture |


| O-04 | Should QAP terms be priced into the quote before the PO, since inspection affects cost? | Priced into quote; agreed after PO | ST-18.1, ST-22.1 | Requirements 11.3 |

| O-05 | Which customers with approved credit terms must still pay before dispatch? | — | ST-23.2 | Requirements 11.3 |

| O-06 | Is TPIA a vendor type onboarded through the vendor flow, or a separate partner list? Also decides how TPIA and logistics partner tokens carry their company (matrix gap 6) | Vendor type; separate partner list with its own tenant type | ST-20.3, ST-22.3, ST-22.4, ST-24.5, EP-09 | Requirements 11.3; matrix gap 6 |

| O-07 | Exact formats for Lead, Quotation, Order and Ref numbers (interim Lead format: D-18; interim Ref No.: D-42) | — | ST-05.3, ST-06.1 | Requirements 11.3 |

| O-08 | Margin rules and approval thresholds for quotes and credit limits | — | ST-02.4, ST-18.1, ST-07.4 | Requirements 11.3 |

| O-09 | How many machining tiers, and what defines each? | — | ST-09.5, ST-17.1 | Requirements 11.3 |

| O-10 | Expected volumes (RFQs per month, users) to size the platform | — | ST-28.6 | Requirements 11.3 |

| O-11 | Who is "Corporate", notified on new orders (FR-OR-11)? | Map to `FACTORY_HUB_MANAGEMENT`; add a role | ST-19.3 | Matrix gap 7 |

| O-12 | e-sign provider | Aadhaar eSign through a licensed provider; a global provider | ST-03.6, ST-08.2, ST-12.2 | Architecture |

| O-13 | Confirm the proposed role codes (`CUSTOMER_USER`, `VENDOR_USER`, the functional `FACTORY_HUB_*` roles, `TPIA_INSPECTOR`, `LOGISTICS_PARTNER`) and the split of rights between super admin and admin | As proposed in requirements section 2; merge or add roles | ST-01.3, ST-01.4, ST-01.7, ST-01.8 | Requirements 11.3 |

| O-14 | Email and SMS providers (interim: D-06) | To be named by eFactory | ST-01.1, ST-01.6, ST-01.7, ST-04.1 | Architecture |

| O-15 | GSTIN and PAN verification provider (interim: D-07) | To be chosen | ST-27.1, ST-06.4, ST-09.4 | Architecture |

| O-16 | Payment gateway | Razorpay; Cashfree; bank virtual accounts for large B2B transfers | ST-27.4 | Architecture |


| O-18 | Cloud: AWS (as the architecture assumes) or Azure? Storage is behind a port either way (D-23); hosting, database, queue and key management differ | AWS Mumbai; Azure Central India | ST-03.1, ST-28.x (deployment) | Architecture |

