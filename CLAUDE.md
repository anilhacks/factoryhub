# eFactory platform

Managed manufacturing marketplace: one web platform for customer onboarding (18 steps), vendor onboarding and validation (18 steps), and the order lifecycle from enquiry to delivery (24 steps).

## Source of truth

These documents define the product, the design and the decisions behind them. Treat them as the baseline for every task here; follow requirement IDs (FR-CO, FR-VO, FR-OR, FR-PS, FR-CF, NFR …) when naming or tracing work.

- Requirements: @"docs/eFactory manufacturing platform requirements.md"
- Architecture: @"docs/eFactory platform architecture.md"
- Decisions: @"docs/eFactory decision log.md" (every decision made and every open decision; record new ones there)

Other inputs: process flowcharts in the repo root (`Cleint Onboarding.jpeg`, `Vendor Onboarding.png`, `Efg Process Flow.png`), the Word version of the requirements, and the UI mock `docs/factoryHubMockScreen.html` (colours, type and layout the web app follows; the older `docs/eFactoryPortalMockScreen.html` is superseded).

## Rules that must never break

- Customers and vendors never see each other's identity. Vendors only see anonymised drawings by eFactory Ref No.; customer-facing views never show vendor name, location, contact or cost.
- Hard gates: no RFQ before KYC + NDA/MSA; no vendor RFQ before anonymisation is confirmed (checklist + second-person check); no live job for an unapproved vendor; no dispatch before inspection pass, QC approval, required payment and customer clearance.
- Vendor payment follows vendor terms, independent of customer receipt.
- Every change to customer, vendor, drawing, quote, order and payment records is audit-logged.

## Stack (architecture v1 draft)

React 19 + TypeScript (Vite, Tailwind, TanStack Query, React Hook Form + Zod, React Router) in `frontend/`, Java 21 + Spring Boot 4 modular monolith in `backend/` (Spring Modulith, Spring Data JPA, Flyway, Gradle) with 16 domain modules, own user management (no external identity provider; static role catalogue in `roles.yml`), REST `/api/v1` with OpenAPI 3.1, PostgreSQL 16 (schema per module, RLS), Redis, S3 (separate `originals` and `anonymised` buckets), event queue with outbox, AWS Mumbai.

Decided so far (details and IDs in the decision log): Spring Boot backend; own user management with static roles in `roles.yml` (named: `FACTORY_HUB_SUPER_ADMIN`, `FACTORY_HUB_ADMIN`, `VENDOR_SUPER_ADMIN`, `VENDOR_ADMIN`, `CUSTOMER_SUPER_ADMIN`, `CUSTOMER_ADMIN`; others proposed); registration by emailed link, self or invited; OTP channel chosen by the user; SMS and WhatsApp only to a verified mobile; field audit schema `field_audit`, order schema `orders`; PO optional at enquiry; drawings previewed with open-source viewers (DWG download-only); anonymised copies made by the server for PDF/JPG/PNG and uploaded cleaned for CAD files, released after a checklist and a second engineer's check (on by default); interim Ref No. `EFG-REF-YYYY-NNNNN`; engineering queries only between factoryHub and the customer; vendor shortlist by skills and verified machines, no tiers until O-09; vendor quotes per unit in INR excl. GST, one per vendor, editable until due; vendor downloads of PDF/images watermarked with the Vendor ID, every download logged; orders only against the accepted quotation, PO value more than 0.5% off flagged to Sales (not refused), interim `ORD-%06d` and `VPO-%06d`, "Corporate" = Management; one vendor PO per vendor on its own payment terms; production stages fixed in configuration, reported in order by the vendor, client sees stage names only (no vendor, notes or photos); row-level security per tenant, the API working as NOLOGIN role `factoryhub_app` (add an `app_isolate` policy for every new tenant table); QAP per order approved by the client, hold-point stages gated on it, inspections at the Hub by default, NCRs with rework/reject/client concession, QC documents verified (no vendor identity) and approved by the client; TPIA by name until O-06; RFQ part material, process and other selections are cascading lists from `rfq-selections.yml` (codes stored per part revision; never reuse a code); receipts entered by Finance, every order paid in full before dispatch unless Finance releases it with a reason (interim for O-05), margin visible to `finance:view` only; vendor payables due by PO terms from the later of invoice date and inspection pass, paid only after inspection pass; one shipment per order, partner by name until O-06, ETA with a 3-day buffer, tracking and proof of delivery entered by hand, the client never sees partner, docket or notes; admins (`task:assign`) assign tasks by hand and keep auto-assignment rules by record number pattern (most specific rule, least-loaded qualified person); the sign-in second step can be switched off (`second-factor-enabled`, default on) only for the GCP demo (`deploy/gcp`, Spot VM). Email/SMS senders and the GSTIN/PAN verifier are fakes until providers are named (exception: the GCP demo may send email through Brevo SMTP, D-76): never call a real provider without being told which. Open decisions are listed only in the decision log; don't assume an answer without asking, and record each new decision there.

## Local development

See `README.md`. PostgreSQL is the shared container `alpineslate-postgres-1` (databases `factoryhub`, `factoryhub_test`; don't touch the other projects' databases there); Redis is `factoryhub-redis` on port 6380 (`docker/compose.yaml`). Migrations go in `backend/src/main/resources/db/migration/<module>/` named `V<yyyy>_<MM>_<dd>_<HHmm>__<schema>_<what>.sql`; never edit a migration once it has run outside a developer machine, add a new one instead. Run `./gradlew test` in `backend/` and `npm test`, `npm run typecheck`, `npm run lint` in `frontend/`; after API changes run `npm run gen:api` with the API running.
