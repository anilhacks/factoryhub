# eFactory requirements traceability matrix

Dec 20, 2026 · @Anil

## How to use the matrix

All 102 numbered requirements trace to at least one user story, and every one of the 138 stories traces back to a requirement or an architecture decision. The matrix links four sources: the three approved process flowcharts, *eFactory manufacturing platform requirements* (20 Dec 2026), *eFactory platform architecture* v1 draft, and *eFactory platform backlog: epics, stories and tasks*.

| Column | Holds | Source |
| --- | --- | --- |
| Req | Requirement ID | Requirements document |
| Step | Step number in the process flowchart (C = customer onboarding, V = vendor onboarding, O = end-to-end order flow) | Flowcharts |
| Stories | Backlog story IDs that deliver the requirement | Backlog |
| Module | Backend module that owns it | Architecture, backend modules |
| API | Main endpoints, as listed in the architecture or added by a story | Architecture, REST API |
| Data | Schema.table | Architecture, database |
| Events | Domain events emitted or consumed | Architecture, workflow and events |
| Phase | Release from requirements section 11.2 | Requirements |

Test cases follow the story: each acceptance criterion in story ST-NN.n becomes test case TC-NN.n-k. A requirement is verified when all its stories’ test cases pass.

| Requirement group | Count | Traced to stories |
| --- | --- | --- |
| Customer onboarding (FR-CO) | 19 | 19 |
| Vendor onboarding (FR-VO) | 20 | 20 |
| Pre-order (FR-OR) | 11 | 11 |
| Post-sales (FR-PS) | 15 | 15 |
| Cross-cutting (FR-RBAC, FR-CF, FR-DM, FR-NT, FR-FN, FR-WF, FR-SR) | 25 | 25 |
| Numbering, integrations, reports (sections 8.5, 9.2, 11.1) | 0 numbered; 6 ID formats, 10 integrations, 8 reports | All |
| Non-functional (NFR) | 13 | 13 |
| **Total numbered** | **103** | **103** |

## Customer onboarding (FR-CO)

Steps C1–C9 are delivered by the customer epics EP-06 to EP-08; steps C10–C18 reuse the order lifecycle epics.

| Req | Step | Requirement | Stories | Module | API | Data | Events | Phase |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| FR-CO-01 | C1 | Self-registration by emailed link, OTP by chosen channel, Lead, duplicate check | ST-01.1, ST-01.6, ST-06.1, ST-06.2 | Identity & access, Customer | POST /auth/registration-links, GET /auth/registration-links/{token}, POST /auth/signup, /auth/otp, /auth/verify-otp, POST /customers | iam.user, iam.registration\_link, iam.otp\_challenge, customer.customer, rfq.lead | RegistrationLinkRequested, RegistrationCompleted | 1 |
| FR-CO-01a | C1 | Sign-up by invitation from Sales or RM | ST-01.7, ST-06.1, ST-06.2 | Identity & access, Customer | POST /invitations, GET /invitations, POST /invitations/{id}/resend, /cancel | iam.invitation, iam.registration\_link, rfq.lead | InvitationSent, RegistrationCompleted | 1 |
| FR-CO-02 | C2 | KYC upload with checklist | ST-06.3, ST-03.1 | Customer, Documents | POST /customers/{id}/kyc-documents, POST /files/upload-urls | customer.kyc\_document, docs.file | — | 1 |
| FR-CO-03 | C3 | Verify credentials, approve or reject, resubmit | ST-06.4, ST-06.5, ST-27.1 | Customer | PATCH /customers/{id}/kyc | customer.kyc\_document, customer.customer\_status\_history | CustomerKycApproved | 1 |
| FR-CO-04 | C4 | Manufacturing needs profile | ST-07.1 | Customer | PUT /customers/{id}/needs-profile | customer.needs\_profile | — | 1 |
| FR-CO-05 | C5 | RM and engineer assignment | ST-07.2 | Customer | Assignment endpoints (new) | customer.rm\_assignment | — | 1 |
| FR-CO-06 | C6 | Payment terms or credit assessment | ST-07.3, ST-07.4, ST-02.4 | Customer, Finance | POST /customers/{id}/credit-requests | customer.payment\_terms, finance.credit\_limit | — | 1 |
| FR-CO-07 | C7 | NDA and MSA, e-sign, block RFQ until signed | ST-08.1, ST-08.2, ST-08.3, ST-03.6 | Customer, Documents | Agreement endpoints (new), webhooks/{provider} | docs.agreement, docs.signature\_request | — | 1 (e-sign: 3) |
| FR-CO-08 | C8 | Customer ID EFG-CLT-XXXX, ERP and CRM sync, activate | ST-08.4, ST-05.3, ST-27.2 | Customer | Activate action (new) | customer.customer | CustomerActivated | 1 (ERP sync: 3) |
| FR-CO-09 | C9 | Portal access and training | ST-08.5 | Customer | — | training\_completion (new) | — | 1 |
| FR-CO-10 | C10 | First RFQ upload, multi-part, revisions, preview | ST-14.3, ST-14.4 | RFQ & engineering | POST /rfqs, GET /rfqs/{id} | rfq.rfq, rfq.part, rfq.part\_revision | RfqCreated | 1 |
| FR-CO-10A | C10 | Part selections from configuration: material (category, type, material, grade), process, surface treatment (built, D-67) | ST-14.6 | RFQ & engineering | GET /rfqs/part-selections, POST/PUT /rfqs/{id}/parts (selections) | rfq.part\_revision.selections; config `rfq-selections.yml` | — | 1 |
| FR-CO-11 | C11 | Feasibility and DFM per part | ST-16.1 | RFQ & engineering | PUT /rfqs/{id}/parts/{partId}/review | rfq.part\_review | — | 1 |
| FR-CO-12 | C12 | Threaded engineering queries | ST-16.2, ST-16.3 | RFQ & engineering | /rfqs/{id}/queries (raise, messages, close, reopen), GET /rfqs/query-metrics | rfq.query, rfq.query\_message | — | 1 |
| FR-CO-13 | C13 | Formal quotation, PDF | ST-18.2 | Quotation | POST /rfqs/{id}/quotations/{qid}/send, GET /rfqs/{id}/client-quotations (D-52, D-55) | quote.quotation, quote.quotation\_line | — | 1 |
| FR-CO-14 | C14 | Approve, reject or revise; validity | ST-18.3 | Quotation | POST /rfqs/{id}/client-quotations/{qid}/accept, /reject, /request-revision | quote.quotation | QuotationAccepted | 1 |
| FR-CO-15 | C15 | PO issuance, Order Number | ST-19.1, ST-19.2 | Order | POST /rfqs/{rfqId}/orders; /my-orders, PUT /my-orders/{id}/po (D-58) | orders.sales\_order, orders.order\_line | OrderCreated | 1 |
| FR-CO-16 | C16 | QAP approval | ST-22.1, ST-22.2 | Quality & inspection | PUT /orders/{id}/quality/qap, POST /my-orders/{id}/quality/qap/approve (D-64) | quality.qap, quality.ctq\_parameter, quality.hold\_point | — | 2 |
| FR-CO-17 | C17 | Stage tracking, delivery to works or Hub | ST-21.2, ST-24.4 | Production tracking, Logistics | GET /my-orders/{id}/tracking (D-61) | prod.stage\_update, logistics.shipment | — | 1 (routing: 2) |
| FR-CO-18 | C18 | Feedback and Active Verified Partner | ST-25.2, ST-25.4 | Order, Customer | POST /orders/{id}/feedback | feedback (new), customer.customer\_status\_history | OrderCompleted | 2 |

“New” marks an endpoint or table the story adds that the architecture does not yet list; section 8 collects them.

## Vendor onboarding (FR-VO)

Steps V1–V18 map onto FR-VO-01 to FR-VO-18 (V1 also covers FR-VO-01a) and are delivered by EP-09 to EP-12; FR-VO-19 (scorecard) has no flowchart step and is delivered by EP-13.

| Req | Step | Requirement | Stories | Module | API | Data | Events | Phase |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| FR-VO-01 | V1 | Self-registration from QR or public link via emailed link, OTP by chosen channel; full application and machinery list after sign-in | ST-01.1, ST-01.6, ST-09.1, ST-09.6, ST-09.2 | Identity & access, Vendor | POST /auth/registration-links, POST /auth/signup, /auth/otp, POST /vendor-applications | iam.registration\_link, vendor.vendor, vendor.vendor\_contact, vendor.machine | RegistrationLinkRequested, RegistrationCompleted | 1 |
| FR-VO-01a | V1 | Registration by invitation from Vendor Management | ST-01.7, ST-09.1 | Identity & access, Vendor | POST /invitations, GET /invitations, POST /invitations/{id}/resend, /cancel | iam.invitation, iam.registration\_link, vendor.vendor | InvitationSent, RegistrationCompleted | 1 |
| FR-VO-02 | V2 | Mandatory documents check, loop | ST-09.3 | Vendor | Completeness check (in application flow) | vendor.vendor\_status\_history | — | 1 |
| FR-VO-03 | V3 | Desk screening, skill tags, tier | ST-09.4, ST-09.5, ST-27.1 | Vendor | PATCH /vendors/{id}/screening | vendor.skill\_tag, vendor.vendor | — | 1 |
| FR-VO-04 | V4 | Schedule site visit, calendar | ST-10.1 | Field audit | POST /vendors/{id}/audits | field_audit.audit | — | 1 |
| FR-VO-05 | V5 | On-site location check with GPS and photos | ST-10.2 | Field audit | PATCH /audits/{id} | field_audit.audit\_checklist\_item, field_audit.evidence\_photo | — | 1 (offline PWA: 2) |
| FR-VO-06 | V6 | Location verified, flagged or rejected | ST-10.3 | Field audit | PATCH /audits/{id} | field_audit.audit, vendor.vendor\_status\_history | VendorLocationFlagged | 1 |
| FR-VO-07 | V7 | Infrastructure checklist with scores | ST-10.4 | Field audit | PATCH /audits/{id} | field_audit.audit\_checklist\_item | — | 1 |
| FR-VO-08 | V8 | Pre-qualification report | ST-10.5 | Field audit, Documents | Report render (new) | docs.file | — | 1 |
| FR-VO-09 | V9 | Machine capability audit, calibration | ST-11.1 | Field audit, Vendor | PATCH /audits/{id} | vendor.machine, field_audit.audit\_checklist\_item | — | 1 |
| FR-VO-10 | V10 | Workforce and QMS check | ST-11.2 | Field audit | PATCH /audits/{id} | field_audit.audit\_checklist\_item | — | 1 |
| FR-VO-11 | V11 | Sample job or FAI | ST-11.3 | Field audit | Sample job endpoints (new) | sample\_job, measurement (new) | — | 1 |
| FR-VO-12 | V12 | Approve, CAPA with 30-day re-audit, reject | ST-11.4 | Field audit, Vendor | Decision action (new) | field_audit.capa | — | 1 |
| FR-VO-13 | V13 | Rate benchmarking and negotiation | ST-12.1 | Vendor | PUT /vendors/{id}/rate-card | vendor.rate\_card | — | 1 |
| FR-VO-14 | V14 | NDA, SLA, QAP, confidentiality signed | ST-12.2, ST-03.6 | Vendor, Documents | Agreement endpoints (new) | docs.agreement, docs.signature\_request | — | 1 (e-sign: 3) |
| FR-VO-15 | V15 | Agreement on hold with reminders | ST-12.3 | Vendor | — (scheduled job) | wf.task | — | 1 |
| FR-VO-16 | V16 | Vendor ID EFG-VND-XXXX, ERP mapping | ST-12.4, ST-05.3, ST-27.2 | Vendor | Activate action (new) | vendor.vendor, vendor.machine | VendorApproved | 1 (ERP sync: 3) |
| FR-VO-17 | V17 | Portal activation and training | ST-12.5 | Vendor, Identity & access | — | training\_completion (new) | — | 1 |
| FR-VO-18 | V18 | Pilot jobs only until Hub inspection passes | ST-12.6, ST-25.4 | Vendor, Quality | Shortlist rule | vendor.vendor\_status\_history | OrderCompleted | 1 (upgrade: 2) |
| FR-VO-19 | — | Vendor scorecard | ST-13.1, ST-13.2, ST-13.3 | Vendor | Shortlist ranking | vendor.scorecard | InspectionFailed, ShipmentDelivered, VendorQuoteSubmitted | 3 |

## Order lifecycle (FR-OR, FR-PS)

Order flow steps O1–O24 map one to one onto FR-OR-01 to FR-OR-11 and FR-PS-12 to FR-PS-24; FR-PS-25 and FR-PS-26 (production tracking) have no flowchart step.

| Req | Step | Requirement | Stories | Module | API | Data | Events | Phase |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| FR-OR-01 | O1 | Client registration and Lead Number | ST-14.1 | RFQ & engineering | POST /rfqs/enquiries, POST /rfqs | rfq.rfq | CustomerRegistered (links the enquiry) | 1 |
| FR-OR-02 | O2 | Verify client details, loop | ST-14.2 | RFQ & engineering | POST /rfqs/{id}/actions (verify-details, return-details) | rfq.rfq, rfq.rfq\_status\_history | — | 1 |
| FR-OR-03 | O3 | Route to back office engineer queue | ST-14.5 | RFQ & engineering, Workflow | PUT /rfqs/{id}/engineer (least-loaded on entering review) | wf.task | RfqSubmitted | 1 |
| FR-OR-04 | O4 | Anonymise drawings, assign Ref No. | ST-15.1, ST-15.2, ST-15.3 | Anonymisation | /rfqs/{id}/anonymisation (flatten, cleaned, exclude, release, approve, reject) | anon.ref\_number, anon.anonymised\_file, anon.release | DrawingsReleased | 1 |
| FR-OR-05 | O5 | Back office review and queries | ST-16.1, ST-16.2 | RFQ & engineering | PUT /rfqs/{id}/parts/{partId}/review, /rfqs/{id}/queries; gate rfq-parts-reviewed | rfq.part\_review, rfq.query, rfq.query\_message | — | 1 |
| FR-OR-06 | O6 | Shortlist vendors, send anonymised RFQ | ST-17.1, ST-17.2, ST-17.3, ST-17.4, ST-13.2 | RFQ & engineering, Quotation | GET /rfqs/{id}/vendors, POST /rfqs/{id}/vendor-invites, GET /vendor-rfqs, PUT /vendor-rfqs/{ref}/quote | quote.vendor\_invite, quote.vendor\_quote, quote.vendor\_quote\_line | VendorQuoteSubmitted | 1 |
| FR-OR-07 | O7 | Compare quotes, decide to quote | ST-17.5 | Quotation | GET /rfqs/{id}/vendors, PUT /rfqs/{id}/vendor-selections, POST /rfqs/{id}/no-quote | quote.vendor\_quote, quote.part\_selection | — | 1 |
| FR-OR-08 | O8 | Customer quote from cost plus margin | ST-18.1, ST-18.2, ST-02.4 | Quotation | POST /rfqs/{id}/quotations, PUT …/{qid}, POST …/{qid}/send, /approve, /return (D-53) | quote.quotation, quote.quotation\_line, quote.setting | — | 1 |
| FR-OR-09 | O9 | Follow-up, revisions | ST-18.4, ST-18.5 | Quotation | POST /rfqs/{id}/quote-activities; expiry reminder job (D-56) | quote.quotation, quote.activity, wf.task | — | 1 |
| FR-OR-10 | O10 | Order confirmed or archived with reason | ST-18.5 | Quotation | POST /rfqs/{id}/mark-lost; /settings/lost-reasons (D-56); order confirmation in EP-19 | quote.lost\_enquiry, quote.lost\_reason | — | 1 |
| FR-OR-11 | O11 | Order Number, notifications, lock price and specs | ST-19.2, ST-19.3 | Order | POST /orders/{id}/confirm (D-57) | orders.sales\_order, orders.order\_line | OrderCreated | 1 |
| FR-PS-12 | O12 | Operations acceptance, escalation | ST-20.1 | Order | POST /orders/{id}/accept (D-59) | orders.sales\_order; history in audit\_log | — | 1 |
| FR-PS-13 | O13 | Signals to machining, material, logistics, TPIA vendors | ST-20.2, ST-20.3 | Order | POST /orders/{id}/vendor-pos, /vendor-pos (D-60); partner instructions wait for O-06 | orders.vendor\_po, orders.vendor\_po\_line, orders.vendor\_po\_file | — | 1 |
| FR-PS-14 | O14 | Hold-point inspections, NCR | ST-22.3, ST-22.4, ST-22.5 | Quality & inspection | POST /inspections/{id}/schedule · /results, POST /ncrs/{id}/disposition (D-64, D-65) | quality.inspection, quality.inspection\_measurement, quality.ncr | — (NCR email; event with EP-24) | 2 (built) |
| FR-PS-15 | O15 | QC document verification, client approval | ST-22.6 | Quality & inspection | POST /qc-documents/{id}/verify, POST /my-orders/{id}/quality/pack/approve (D-66) | quality.qc\_document, quality.qc\_pack, docs.file | — | 2 (built) |
| FR-PS-16 | O16 | Payment check, hold dispatch | ST-23.2 | Finance & payments | GET /orders/{id}/payments, POST /orders/{id}/payment-release · /payment-request, GET /my-orders/{id}/payments (D-68) | finance.receipt, finance.order\_payment | — (payment request email; interim for O-05) | 2 (built) |
| FR-PS-17 | O17 | Client dispatch clearance | ST-24.1 | Logistics | POST /my-orders/{id}/dispatch/clearance (D-70) | logistics.dispatch\_clearance | — (email to Logistics) | 2 (built) |
| FR-PS-18 | O18 | Logistics booking, ETA with buffer, e-way bill | ST-24.3, ST-27.5, ST-27.6 | Logistics | POST /orders/{id}/dispatch/shipment (D-70) | logistics.shipment | — (e-way bill number by hand until ST-27.6) | 2 (built, integrations open) |
| FR-PS-19 | O19 | Delivery scope routing | ST-24.4 | Logistics | POST /orders/{id}/dispatch/shipment (scope FACTORY\_HUB or CLIENT, D-70) | logistics.shipment | — | 2 (built) |
| FR-PS-20 | O20 | Vendor payment by vendor terms | ST-23.3 | Finance & payments | GET /finance/payables, POST /finance/payables/{poId}/invoice, /finance/invoices/{id}/paid · /reject, POST /vendor-pos/{no}/invoice, GET /vendor-payments (D-69) | finance.vendor\_payable | — | 2 (built) |
| FR-PS-21 | O21 | Transit tracking, proof of delivery | ST-24.5, ST-27.5 | Logistics | POST /orders/{id}/dispatch/shipment/tracking · /delivery, GET /my-orders/{id}/dispatch/pod/{fileId} (D-70) | logistics.tracking\_event, logistics.pod\_file | OrderDelivered | 2 (built; webhook with ST-27.5) |
| FR-PS-22 | O22 | Order completed, ERP sync | ST-25.1, ST-27.2 | Order | Complete action (new) | orders.sales\_order | OrderCompleted | 2 |
| FR-PS-23 | O23 | Feedback, complaint on low rating | ST-25.2, ST-25.3 | Order | POST /orders/{id}/feedback | feedback, complaint (new) | — | 2 |
| FR-PS-24 | O24 | Close order, first-order upgrades | ST-25.4 | Order, Customer, Vendor | — (event-driven) | customer and vendor status history | OrderCompleted | 2 |
| FR-PS-25 | — | Vendor stage updates, customer view | ST-21.1, ST-21.2 | Production tracking | GET · POST /vendor-pos/{poNumber}/production (D-61) | prod.stage\_plan, prod.stage\_update | — | 1 |
| FR-PS-26 | — | Planned vs actual, late alerts | ST-21.3 | Production tracking | GET /orders/{id}/production, PUT …/plan (D-61); late-alert job in phase 2 | prod.stage\_plan | — | 2 |

## Cross-cutting requirements

The 25 cross-cutting requirements trace to shared-core stories plus the architecture controls that enforce them; confidentiality (FR-CF) is enforced in three layers: API serializers, database row-level security and separate storage buckets.

| Req | Requirement | Stories | Module | Architecture control | Phase |
| --- | --- | --- | --- | --- | --- |
| FR-RBAC-01 | Fixed role catalogue in configuration, permissions per role and field | ST-01.3, ST-01.4, ST-01.8, ST-12.1 | Identity & access | `roles.yml` catalogue, method guards, field-mask serializers per audience, iam.user\_role | 1 |
| FR-RBAC-02 | Audit log of every change | ST-05.1, ST-05.2 | Reporting & audit log | audit\_log.audit\_entry, append-only | 1 |
| FR-CF-01 | Vendors see anonymised records by Ref No. only | ST-15.4, ST-17.3, ST-20.2, ST-28.3 | Anonymisation | Vendor DTOs, anonymised bucket, RLS by vendor ID (D-63) | 1 |
| FR-CF-02 | Customers never see vendor details | ST-15.6, ST-21.2, ST-04.1 | All customer-facing | Customer DTOs, template scan | 1 |
| FR-CF-03 | Release needs checklist and second check | ST-15.3 | Anonymisation | anon.release\_check; only Anonymisation writes to the anonymised bucket | 1 |
| FR-CF-04 | Inspections default to the Hub | ST-22.3 | Quality & inspection | Justification required for the production site (LOCATION\_REASON\_REQUIRED, D-64) | 2 (built) |
| FR-CF-05 | Watermark and log vendor downloads | ST-15.5, ST-03.2 | Anonymisation, Documents, Quotation | Vendor downloads through GET /vendor-rfqs/{ref}/files/{fileId}: stamped with Vendor ID and date (PDF, images), logged, bulk alert | 1 |
| FR-CF-06 | No direct customer–vendor messaging | ST-15.6 | All | No messaging endpoint spans tenants | 1 |
| FR-DM-01 | Central document store | ST-03.1 | Documents & e-sign | docs.file with classification; four buckets | 1 |
| FR-DM-02 | Versions; orders lock to revisions | ST-03.3, ST-14.4, ST-19.2 | Documents, RFQ, Order | rfq.part\_revision; order lines hold revision IDs | 1 |
| FR-DM-03 | Expiry reminders 30 days ahead | ST-03.5, ST-11.1, ST-11.2 | Documents | Daily expiry job | 1 |
| FR-DM-04 | Template engine | ST-03.4, ST-08.1, ST-12.2 | Documents | docs.template, server-side PDF | 1 |
| FR-DM-05 | E-signature with signed-copy storage | ST-03.6 | Documents | docs.signature\_request, signed webhook | 3 (upload fallback: 1) |
| FR-NT-01 | Email, SMS, WhatsApp on status changes | ST-04.1, ST-04.3 | Notification | Event consumers, notify.notification\_template | 1 (WhatsApp: 3) |
| FR-NT-02 | Task inbox with SLA and escalation | ST-02.3, ST-14.5 | Workflow engine | wf.task, escalation job | 1 |
| FR-NT-03 | Channel preferences | ST-04.2 | Notification | notify.user\_preference | 1 |
| FR-NT-04 | SMS and WhatsApp only to a verified mobile | ST-01.1, ST-04.1, ST-04.3 | Notification, Identity & access | iam.user mobile-verified flag checked before SMS | 1 |
| FR-FN-01 | Advance, milestone or credit terms | ST-07.3, ST-07.4, ST-23.5 | Customer, Finance | customer.payment\_terms, finance.credit\_limit | 1 |
| FR-FN-02 | Receipts; block dispatch without payment | ST-23.1, ST-23.2, ST-24.2, ST-27.4 | Finance & payments | finance.receipt, finance.order\_payment; dispatch gate `order-dispatch-ready` (D-68, D-70) | 2 (built; gateway with ST-27.4) |
| FR-FN-03 | Vendor payments by vendor terms | ST-23.3, ST-27.4 | Finance & payments | finance.vendor\_payable; due from the later of invoice date and inspection pass (D-69) | 2 (built) |
| FR-FN-04 | GST invoices, credit notes, e-way bills via ERP | ST-27.2, ST-27.6 | Finance & payments | finance.invoice\_ref, ERP adapter | 3 |
| FR-FN-05 | Margin per order | ST-18.1, ST-23.4, ST-26.7 | Quotation, Finance | Margin = subtotal − vendor POs − order costs, `finance:view` only (D-68) | 1 (order margin built) |
| FR-WF-01 | Status lists, transitions with role, fields, reason | ST-02.1 | Workflow engine | wf.workflow\_definition, transition\_log, \*\_status\_history | 1 |
| FR-WF-02 | Hard gates | ST-02.2 and gate stories in section 7 | Workflow engine | Named guard functions | 1 |
| FR-SR-01 | Free-text search on the Customers and Vendors lists | ST-06.6, ST-09.7 | Customer, Vendor | `q` parameter on GET /customers and GET /vendors; same permission check as the list; bank details excluded | 1 |

### Numbering, integrations and reports

| Item | Source | Stories |
| --- | --- | --- |
| Lead, Customer ID, Vendor ID, Ref No., Quotation, Order numbers | Section 8.5 | ST-05.3, ST-06.1, ST-08.4, ST-12.4, ST-15.1, ST-18.2, ST-19.2 |
| ERP | Section 9.2 | ST-27.2 |
| CRM | Section 9.2 | ST-27.3 |
| GSTIN and PAN verification | Section 9.2 | ST-27.1 |
| E-signature | Section 9.2 | ST-03.6 |
| Payment gateway and bank feed | Section 9.2 | ST-27.4 |
| Logistics partner | Section 9.2 | ST-27.5 |
| E-invoice and e-way bill | Section 9.2 | ST-27.6 |
| Email, SMS, WhatsApp | Section 9.2 | ST-01.1, ST-04.1, ST-04.3 |
| Maps and geolocation | Section 9.2 | ST-10.2 |
| CAD viewer | Section 9.2 | ST-14.3 |
| Customer and vendor portal dashboards (built, D-62) | Section 11.1 | ST-26.1, ST-26.2 |
| Sales pipeline report | Section 11.1 | ST-26.3 |
| Onboarding funnel | Section 11.1 | ST-26.4 |
| Operations board (back-office home built, D-62; full board with EP-22, EP-24) | Section 11.1 | ST-26.5 |
| Quality report | Section 11.1 | ST-26.6 |
| Vendor scorecard | Section 11.1 | ST-13.1 |
| Finance report | Section 11.1 | ST-26.7 |
| Customer dashboard | Section 11.1 | ST-26.1 |
| Vendor dashboard | Section 11.1 | ST-26.2 |

## Non-functional requirements (NFR)

All 13 NFRs map to a story and an architecture control; four of them (NFR-05, NFR-06, NFR-07, NFR-10) can only be verified by measurement in staging or production, not by functional tests.

| Req | Area | Target | Stories | Architecture control | How verified |
| --- | --- | --- | --- | --- | --- |
| NFR-01 | Security | TLS in transit, AES-256 at rest, role and field masking | ST-28.2, ST-28.3, ST-01.3 | KMS on disks and buckets, column encryption for bank and PAN, WAF, RLS | Config review, penetration test |
| NFR-02 | Authentication | Password plus OTP by the user's chosen channel (email or SMS); 2FA for back office, mandatory for Admin and Finance; session timeout | ST-01.1, ST-01.2, ST-01.5, ST-01.8 | Own user management in Identity & access: Argon2id passwords, platform-issued 15-min JWT (KMS key) plus rotating refresh token, TOTP | Functional and security tests |
| NFR-03 | IP protection | Signed time-limited URLs, watermark, view and download logs | ST-03.2, ST-15.4, ST-15.5 | 5-minute presigned URLs, anonymised bucket | Functional and security tests |
| NFR-04 | Data protection | DPDP Act 2023, data in India | ST-28.7, ST-28.1 | AWS ap-south-1, second region inside India | Compliance review |
| NFR-05 | Availability | 99.5% monthly uptime | ST-28.5, ST-28.1 | Multi-AZ RDS, 2+ API tasks, uptime alerts | Monthly uptime report |
| NFR-06 | Performance | Pages under 3 s; 200 MB resumable CAD upload | ST-28.6, ST-03.1 | CloudFront, direct-to-S3 multipart upload | Load test, upload test |
| NFR-07 | Scalability | 1,000 customers, 500 vendors, 5,000 active orders | ST-28.6 | Auto-scaling Fargate, read replica | Load test |
| NFR-08 | Usability | Responsive phone to desktop; field use on phone; Hindi later | ST-28.8, ST-10.2, ST-10.6, ST-21.1 | Mobile-first layout, PWA, i18n keys | Viewport tests, field trial |
| NFR-09 | Auditability | Immutable log kept 8 years | ST-05.1 | Append-only audit\_entry, retention policy | Tamper test, retention config |
| NFR-10 | Backup and recovery | Daily backups, PITR, RPO under 24 h, RTO under 4 h | ST-28.4 | RDS PITR 35 days, cross-region snapshot | Quarterly restore drill |
| NFR-11 | Configurability | Workflow, approvals, SLAs, numbering, checklists, templates without code | ST-02.1, ST-02.4, ST-03.4, ST-05.3, ST-09.5, ST-10.4 | Workflow as data | Admin change test |
| NFR-12 | Integration | REST APIs with auth and webhooks | ST-27.7 | OpenAPI 3.1, signed outbound webhooks | Contract tests |
| NFR-13 | Registration links | Single-use, hashed, expiring links; resend cancels earlier links; rate limits; no account enumeration; audit-logged | ST-01.6, ST-01.7 | Random 256-bit token, SHA-256 hash in iam.registration\_link, gateway rate limits | Security tests (reuse, expiry, enumeration) |

## Hard gates

Sixteen gates stop a record from moving forward: the eight in FR-WF-02 plus eight more from the flowcharts’ decision points. Each one is a guard function in the workflow engine (ST-02.2) and has its own test case. Error codes are proposals in the architecture’s problem+json style; only KYC\_DOCUMENT\_MISSING is named in the architecture today. The four dispatch gates are built as one check (D-70): booking a shipment is refused with DISPATCH\_NOT\_READY listing the missing items (quality, payment, clearance), and each case is tested.

| Gate | Source | Blocks | Story | Error code | Test |
| --- | --- | --- | --- | --- | --- |
| KYC verified before RFQ | FR-WF-02, FR-CO-03 | POST /rfqs | ST-08.3 | KYC\_NOT\_VERIFIED | TC-08.3-1 |
| NDA and MSA signed before RFQ | FR-WF-02, FR-CO-07 | POST /rfqs | ST-08.3 | AGREEMENTS\_NOT\_SIGNED | TC-08.3-2 |
| Anonymisation confirmed before vendor invite | FR-WF-02, FR-OR-04, FR-CF-03 | POST /rfqs/{id}/vendor-invites | ST-15.3, ST-17.2 | DRAWINGS\_NOT\_RELEASED | TC-17.2-1 |
| Vendor approved before live job | FR-WF-02, FR-VO-18 | Shortlist, vendor PO | ST-17.1, ST-12.6 | VENDOR\_NOT\_APPROVED | TC-17.1-2 |
| Pilot vendors only on low-risk jobs | FR-VO-18 | Shortlist | ST-12.6 | PILOT\_JOB\_NOT\_ALLOWED | TC-12.6-1 |
| Inspection passed before dispatch | FR-WF-02, FR-PS-14 | Dispatch | ST-24.2 | INSPECTION\_NOT\_PASSED | TC-24.2-1 |
| QC documents approved before dispatch | FR-WF-02, FR-PS-15 | Dispatch | ST-24.2 | QC\_DOCS\_NOT\_APPROVED | TC-24.2-2 |
| Required payment received before dispatch | FR-WF-02, FR-PS-16, FR-FN-02 | Material lift, dispatch | ST-23.2, ST-24.2 | PAYMENT\_REQUIRED | TC-24.2-3 |
| Customer clearance before dispatch | FR-WF-02, FR-PS-17 | Dispatch | ST-24.2 | DISPATCH\_NOT\_CLEARED | TC-24.2-4 |
| Vendor documents complete | FR-VO-02 | Desk screening | ST-09.3 | VENDOR\_DOCUMENTS\_INCOMPLETE | TC-09.3-1 |
| Vendor location verified | FR-VO-06 | Infrastructure assessment, pre-qualification | ST-10.3 | LOCATION\_NOT\_VERIFIED | TC-10.3-1 |
| Vendor technically approved | FR-VO-12 | Commercials | ST-11.4 | TECHNICAL\_APPROVAL\_PENDING | TC-11.4-1 |
| Vendor agreements signed | FR-VO-15 | Vendor ID, activation | ST-12.3, ST-12.4 | AGREEMENTS\_NOT\_SIGNED | TC-12.4-1 |
| Quote still valid at approval | FR-CO-14 | Quotation approval | ST-18.3 | QUOTATION\_EXPIRED | TC-18.3-1 |
| Margin or credit above threshold approved | FR-CO-06, FR-OR-08 | Quote send, credit activation | ST-02.4, ST-18.1, ST-07.4 | APPROVAL\_REQUIRED | TC-02.4-1 |
| QAP approved before first hold point | FR-CO-16 | Hold-point inspection | ST-22.2 | QAP\_NOT\_APPROVED | TC-22.2-1 |

## Gaps and differences to resolve

No requirement is untraced, but tracing found ten places where the architecture draft did not match the requirements; one is closed. Each needs an architecture update or a decision before the affected stories are built.

| # | Gap | Where | Affected stories | Proposed resolution |
| --- | --- | --- | --- | --- |
| 1 | Architecture status machines are shorter than the requirements lists: they omit KYC Rejected, Agreements Pending, Documents Incomplete, Flagged, CAPA Requested, Agreement on Hold, Inspection Failed, Awaiting Payment, Cancelled, On Hold and Feedback Received | Architecture, workflow; requirements 4.1, 5.1, 7.1 | ST-02.1 | Seed the full lists from the requirements; update the architecture diagrams |
| 2 | ~~The field audit schema is named `audit`, which is easy to confuse with the change log schema `audit_log`~~ | Architecture, database | ST-05.1, EP-10, EP-11 | Closed: renamed to `field_audit` (decision D-08) |
| 3 | Tables used by stories but missing from the architecture: training\_completion, sample\_job, measurement, feedback, complaint, consent, approval\_rule, partner\_instruction | Architecture, database; requirements 9.1 lists Feedback / complaint | ST-08.5, ST-11.3, ST-25.2, ST-25.3, ST-28.7, ST-02.4, ST-20.3 | Add to the owning schemas |
| 4 | Endpoints used by stories but missing from the architecture’s main list: /leads, agreement generation and status, activate actions, RM assignment, payables, QC approval, order complete, partner instructions | Architecture, REST API | Rows marked “new” in sections 2–4 | Add to the OpenAPI spec before build |
| 5 | Events needed but not listed: VendorApplied, CustomerKycRejected, QuotationSent, InspectionPassed, QcDocsApproved | Architecture, domain events | ST-09.1, ST-06.5, ST-18.2, ST-22.4, ST-22.6 | Add to the event catalogue |
| 6 | External logins for TPIA inspectors and logistics partners: tokens carry only a customer or vendor ID as tenant | Requirements section 2; architecture, API auth | ST-20.3, ST-22.4, ST-24.5 | Roles `TPIA_INSPECTOR` and `LOGISTICS_PARTNER` exist (D-04); how their tokens carry their company is open decision O-06 |
| 7 | “Corporate” is notified on new orders but is not a role in section 2 | FR-OR-11 | ST-19.3 | Interim: Management role (D-57); O-11 stays open |
| 8 | FR-CO-08 and FR-VO-16 sync to ERP at activation, but ERP sync is phase 3 | Requirements 11.2 | ST-08.4, ST-12.4, ST-27.2 | Phases 1–2: emit events and offer a CSV export for manual ERP entry |
| 9 | Vendor audits are needed to activate vendors in phase 1, but the field audit app is phase 2 | Requirements 11.2 | EP-10, EP-11 | Phase 1 uses the responsive audit forms; the offline PWA (ST-10.6) follows in phase 2 |
| 10 | E-signature is phase 3, but NDA, MSA and vendor agreements gate phase 1 | Requirements 11.2, FR-CO-07, FR-VO-14 | ST-03.6, ST-08.2, ST-12.2 | Phase 1 accepts scanned signed copies verified by back office |

Assumptions behind this matrix: flowchart step numbers equal the requirement numbers, as the requirements document states; error codes and test case IDs are proposals; story points are first-pass estimates. Open questions and decisions, with the stories they affect, are in the [eFactory decision log](eFactory%20decision%20log.md).
