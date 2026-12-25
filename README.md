# factoryHub: eFactory platform

Managed manufacturing marketplace: customer onboarding, vendor onboarding and the order lifecycle from enquiry to delivery. The product and design are defined in [docs/](docs/):

- [Requirements](docs/eFactory%20manufacturing%20platform%20requirements.md)
- [Architecture](docs/eFactory%20platform%20architecture.md)
- [Backlog](docs/eFactory%20platform%20backlog%20epics,%20stories%20and%20tasks.md)
- [Traceability matrix](docs/eFactory%20requirements%20traceability%20matrix.md)
- [Decision log](docs/eFactory%20decision%20log.md): every decision made and every open decision

## Layout

| Folder | What it holds |
| --- | --- |
| `backend/` | REST API: Java 21, Spring Boot 4.2, Spring Modulith modular monolith, Gradle (Kotlin DSL) |
| `frontend/` | Web app for the customer portal, vendor portal and back office: React 19, TypeScript, Vite, Tailwind CSS, TanStack Query, React Hook Form + Zod, React Router |
| `docker/` | Local services: Redis container, and the script that creates the factoryHub database in the shared Postgres container |
| `docs/` | Requirements, architecture, backlog, traceability matrix, UI mock |

## Prerequisites

- JDK 21 (Temurin)
- Node.js 24 and npm
- Docker Desktop

Gradle comes with the wrapper (`backend/gradlew`); no separate install.

## Local services

PostgreSQL is **not** started by this project. It uses the existing shared container `alpineslate-postgres-1` (Postgres 16 on `localhost:5432`) with its own role and two databases:

| Database | Used by |
| --- | --- |
| `factoryhub` | the API when you run it locally |
| `factoryhub_test` | integration tests (emptied at the start of each test run) |

Redis runs in its own container `factoryhub-redis` on host port **6380**, so it can run next to other projects' Redis or Valkey on 6379.

File storage runs in `factoryhub-storage`: RustFS, an S3-compatible server (D-23; MinIO's public images are no longer published). API on **9000**, web console on **http://localhost:9001** (user `factoryhub`, password `factoryhub-local`). The API creates its buckets (`factoryhub-originals`, `-anonymised`, `-evidence`, `-documents`) and their CORS rule at start-up with the `local` profile; tests use `factoryhub-test-*` buckets. Settings are under `factoryhub.storage` (`FACTORYHUB_STORAGE_ENDPOINT`, `_ACCESS_KEY`, `_SECRET_KEY`). The browser uploads straight to storage with presigned URLs, so the storage container must be running for uploads to work.

```sh
# 1. Start the shared Postgres container (once per machine boot)
docker start alpineslate-postgres-1

# 2. Create the factoryhub roles and databases (first time only; safe to re-run). This also creates the
#    NOLOGIN role factoryhub_app that the API switches to for row-level security (D-63); migrations refuse to
#    run without it. Set factoryhub.database.app-role to blank to turn the switch off.
docker exec -i alpineslate-postgres-1 psql -U postgres < docker/postgres/create-factoryhub-db.sql

# 3. Start Redis and file storage
docker compose -f docker/compose.yaml up -d
```

Local credentials (role `factoryhub`, password `factoryhub`) are for developer machines only.

## Run the API

```sh
cd backend
./gradlew bootRun          # Windows: gradlew.bat bootRun
```

- API: <http://localhost:8080/api/v1>
- OpenAPI spec: <http://localhost:8080/v3/api-docs>, Swagger UI: <http://localhost:8080/swagger-ui.html>
- Health: <http://localhost:8080/actuator/health>

The `local` profile is the default. Flyway applies migrations on start-up. Settings can be overridden with environment variables: `FACTORYHUB_DB_HOST`, `FACTORYHUB_DB_PORT`, `FACTORYHUB_DB_NAME`, `FACTORYHUB_DB_USER`, `FACTORYHUB_DB_PASSWORD`, `FACTORYHUB_REDIS_HOST`, `FACTORYHUB_REDIS_PORT`, `FACTORYHUB_API_PORT`.

Outside the `local` profile the API also needs, and refuses to start without:

| Variable | What it is |
| --- | --- |
| `FACTORYHUB_APP_BASE_URL` | Web app address put in emailed links, for example `https://app.efactory.in` |
| `FACTORYHUB_ENCRYPTION_KEY` | Base64 AES-256 key (32 bytes) that encrypts authenticator secrets. Generate with `openssl rand -base64 32`; keep it in the secrets manager |
| `FACTORYHUB_BOOTSTRAP_SUPER_ADMIN_EMAIL` | Optional. Email of the first System Admin, created at start-up while none exists |
| `FACTORYHUB_SALES_INBOX`, `FACTORYHUB_VENDOR_MANAGEMENT_INBOX` | Who hears about self-registered customers and vendors |

Sign-in rules (password length, lockout, link and code lifetimes, session length) are under `factoryhub.iam.policy` in `application.yml`, following decisions D-14 to D-16 and D-20.

## Run the web app

```sh
cd frontend
npm install
npm run dev                # http://localhost:5173, proxies /api to :8080
```

### Signing in locally

The first System Admin is `admin@factoryhub.local` (local profile). Until that account has a password, each API start writes a fresh set-up link to the API log (fake email: look for `Your factoryHub back office account`; only the latest link works). Open the link, set a password, then set up an authenticator app: System Admin requires two-step sign-in. From the back office you can then invite customers and vendors (Invitations) and create staff (Staff users).

To try customer or vendor registration, use **Register** on the sign-in page; the link and codes appear in the API log.

The **developer sign-in** (`/dev-sign-in`, linked from the sign-in page on the dev server only) still issues a short-lived token for any role without an account. Its endpoint, `POST /api/v1/auth/dev-token`, exists only with the `local` profile and the in-memory signing key, never in staging or production. All tokens stop working when the API restarts, because the local signing key is generated at start-up. A developer token carries a random user ID, so it works for uploads and tasks, but not for screens that need a real account (sending invitations, for example).

### Test data

`node tools/seed-test-data.mjs --log <API log file>` (API running with the `local` profile, its output written to that file) creates, through the API:

- 2 customers in every customer status: `<status>-1@customer.example`, `<status>-2@customer.example`, for example `kyc-submitted-1@customer.example`
- 2 vendors in every vendor status: `<status>-<n>@vendor.example`, for example `desk-screened-2@vendor.example`
- leads and RFQs in each enquiry status built so far, under the active customers: a draft, RFQs in review (one with its drawings already released), one with an open query, one sent to three vendors with two quotes, one closed as not quoted, and Sales enquiries at Lead created, In review and Details incomplete (`LEAD-RFQ-…` and `LEAD-ENQ-…`). Skipped when any RFQ already exists
- 7 staff users: `sales@staff.example` (Sales, relationship manager of the test customers), `tech-sales@staff.example` (Technical Sales Engineer), `vendor-manager@staff.example` (Vendor Management), `auditor@staff.example` (Auditor, booked on every test audit), `management@staff.example` (Management), `engineer@staff.example` and `engineer2@staff.example` (Engineers: RFQ review and anonymisation; two so one can do the second check)

Every test account's password is `Password123#`, and the accounts are already verified. Sign-in still asks for the email code, which the fake email writes to the API log. Customers go through the account set-up for real (needs profile, team, payment terms, NDA and MSA, activation with a Customer ID); `agreements-pending-2` has a signed NDA waiting to be checked. Vendors go through validation for real (site visit with GPS and photos, infrastructure score, pre-qualification report, technical audit with machine checks, QMS, certificate and sample job, rate card, the four agreements, activation with a Vendor ID); `location-verified-1` still needs its infrastructure scores, `capa-requested` vendors have an open CAPA, `agreement-on-hold-2` has one signed copy waiting to be checked. Statuses after Account Active and vendor Active have no workflow actions yet, so the script sets them in the database with a history row saying so. Desk screening uses a tier named "Test tier", because real tiers wait for O-09. Active, pilot-order and approved-active vendors have the skills CNC, VMC and Turning and audit-verified machines, so they appear on an RFQ's vendor shortlist; their users see RFQs sent to them under **RFQs to quote**. To try customer quotations (EP-18), sign in as an engineer, open the RFQ sent to vendors ("Compressor crankshafts"), choose a vendor per part in **Vendors**, then as `sales@staff.example` use **Quotation to the client** on the same page; a margin under 10% goes to `management@staff.example` for approval, and the customer accepts or asks for a revision under **RFQs & quotes**. Quotation defaults and lost reasons are under Settings → Quotations and Lost reasons. To try orders (EP-19, EP-20), the customer opens the accepted quotation under **RFQs & quotes** and uses **Place order** with their PO (or Sales uses **Record client PO** on the lead); Sales confirms it under **Orders** (a PO value more than 0.5% off the quotation needs a note), then Operations (no seeded account: use the developer sign-in with `FACTORY_HUB_OPERATIONS`, or the System Admin) accepts it and issues the vendor PO on the same page. The vendor's users acknowledge it or raise a query under **Purchase orders**. Once acknowledged, the vendor reports production stages on the same PO page (in order, with an optional note and photo); Operations sees planned against actual dates on the order and the client sees the stages under **Orders & tracking**. The stages are listed under Settings → Production stages. Each portal's **Dashboard** summarises the open work: RFQs, quotations to decide and orders for customers; RFQs to quote, POs to acknowledge and stages due for vendors; open tasks and counts by status for the back office. Re-running skips emails that already exist. Local test data only.

## Fake providers

The email and SMS providers and the GSTIN/PAN verification service are not chosen yet. With the `local` profile, fakes stand in, and nothing leaves your machine:

| Provider | Setting | What the fake does |
| --- | --- | --- |
| Email | `factoryhub.notification.email.provider=fake` | Writes each email (recipient, subject, body) to the API log instead of sending it. Read OTPs and registration links there |
| SMS | `factoryhub.notification.sms.provider=fake` | Writes each SMS to the API log instead of sending it |
| GSTIN / PAN | `factoryhub.verification.tax-id.provider=fake` | Checks the format and the GSTIN check character for real; the result depends on the four digits in the PAN |

GSTIN/PAN test numbers:

| GSTIN | PAN | Fake result |
| --- | --- | --- |
| `27AAACE1234F1Z6` | `AAACE1234F` | ACTIVE, legal name `TEST COMPANY AAACE1234F` |
| `27AAACE0000F1ZK` | `AAACE0000F` | NOT_FOUND |
| `27AAACE9999F1Z2` | `AAACE9999F` | INACTIVE |
| `27AAACE1234F1Z7` | `AAACE123F` | INVALID_FORMAT (wrong check character / too short) |

Any other well-formed number whose PAN digits are not `0000` or `9999` is ACTIVE. Outside the `local` profile no fake is configured, so the API cannot send or verify anything until real providers are added.

SMS and WhatsApp may only go to a verified mobile number (FR-NT-04).

## Tests and checks

```sh
cd backend && ./gradlew test     # module boundaries, role catalogue, API smoke tests, sign-up and sign-in flows (needs Postgres and Redis running)
cd frontend && npm test          # Vitest
cd frontend && npm run typecheck # TypeScript
cd frontend && npm run lint      # oxlint
```

On Windows, run `npm test` from a path with an upper-case drive letter (`C:\work\...`, as PowerShell and cmd do). A lower-case `c:` (some Git Bash set-ups) makes Vitest load twice and fail with `Cannot read properties of undefined (reading 'config')`.

`ModularityTests` fails the build if one module uses another module's internal classes, and writes module diagrams to `backend/build/spring-modulith-docs`.

After changing the API, regenerate the front end's typed client from the running API:

```sh
cd frontend && npm run gen:api   # writes src/lib/api/schema.d.ts
```

## Backend conventions

- **One module per business domain**, one top-level package each under `com.efactory.hub`: `iam`, `customer`, `vendor`, `fieldaudit`, `rfq`, `anonymisation`, `quotation`, `order`, `production`, `quality`, `logistics`, `finance`, `documents`, `workflow`, `notification`, `reporting`. Types directly in the module package are its public API; sub-packages (`internal`, `web`, …) are private to the module. `shared` holds small building blocks every module may use.
- **One PostgreSQL schema per module**. The Order module's schema is `orders`, because ORDER is a reserved SQL word.
- **Migrations** live in `backend/src/main/resources/db/migration/<module>/`, named `V<yyyy>_<MM>_<dd>_<HHmm>__<schema>_<what>.sql` so versions from different modules never clash.
- **Domain events** go through the outbox table `wf.event_publication` (Spring Modulith), written in the same transaction as the change.
- **Errors** are RFC 9457 problem+json with a stable `code` (throw `BusinessException`).
- **Roles** are the static catalogue in `backend/src/main/resources/roles.yml` (requirements section 2). The API refuses to start if the file is inconsistent. Codes marked `proposed: true` await confirmation.
