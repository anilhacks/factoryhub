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

## Open decisions

| ID | Question | Options | Affects | Raised in |
| --- | --- | --- | --- | --- |
| O-01 | Which ERP and CRM does eFactory use today, or should the platform include its own CRM? | Existing ERP/CRM adapters; built-in CRM | ST-27.2, ST-27.3, ST-08.4, ST-12.4 | Requirements 11.3; architecture |
| O-02 | Is a PO optional at enquiry? The order flow takes it at registration (step 1), the customer flow after quote approval (step 15) | Optional at enquiry; only after quote approval | ST-14.1, ST-19.1 | Requirements 11.3 |
| O-03 | Must NDA and MSA be signed before the first RFQ (customer flow), or can a new lead get a quote first (order flow)? | Before first RFQ; before first order | ST-08.3, ST-14.1 | Requirements 11.3 |
| O-04 | Should QAP terms be priced into the quote before the PO, since inspection affects cost? | Priced into quote; agreed after PO | ST-18.1, ST-22.1 | Requirements 11.3 |
| O-05 | Which customers with approved credit terms must still pay before dispatch? | — | ST-23.2 | Requirements 11.3 |
| O-06 | Is TPIA a vendor type onboarded through the vendor flow, or a separate partner list? Also decides how TPIA and logistics partner tokens carry their company (matrix gap 6) | Vendor type; separate partner list with its own tenant type | ST-20.3, ST-22.3, ST-22.4, ST-24.5, EP-09 | Requirements 11.3; matrix gap 6 |
| O-07 | Exact formats for Lead, Quotation, Order and Ref numbers (interim Lead format: D-18) | — | ST-05.3, ST-06.1 | Requirements 11.3 |
| O-08 | Margin rules and approval thresholds for quotes and credit limits | — | ST-02.4, ST-18.1, ST-07.4 | Requirements 11.3 |
| O-09 | How many machining tiers, and what defines each? | — | ST-09.5, ST-17.1 | Requirements 11.3 |
| O-10 | Expected volumes (RFQs per month, users) to size the platform | — | ST-28.6 | Requirements 11.3 |
| O-11 | Who is "Corporate", notified on new orders (FR-OR-11)? | Map to `FACTORY_HUB_MANAGEMENT`; add a role | ST-19.3 | Matrix gap 7 |
| O-12 | e-sign provider | Aadhaar eSign through a licensed provider; a global provider | ST-03.6, ST-08.2, ST-12.2 | Architecture |
| O-13 | Confirm the proposed role codes (`CUSTOMER_USER`, `VENDOR_USER`, the functional `FACTORY_HUB_*` roles, `TPIA_INSPECTOR`, `LOGISTICS_PARTNER`) and the split of rights between super admin and admin | As proposed in requirements section 2; merge or add roles | ST-01.3, ST-01.4, ST-01.7, ST-01.8 | Requirements 11.3 |
| O-14 | Email and SMS providers (interim: D-06) | To be named by eFactory | ST-01.1, ST-01.6, ST-01.7, ST-04.1 | Architecture |
| O-15 | GSTIN and PAN verification provider (interim: D-07) | To be chosen | ST-27.1, ST-06.4, ST-09.4 | Architecture |
| O-16 | Payment gateway | Razorpay; Cashfree; bank virtual accounts for large B2B transfers | ST-27.4 | Architecture |
| O-17 | CAD viewer for in-browser preview | Open-source viewer; licensed viewer for STEP and DWG | ST-14.3, ST-15.5 | Architecture |
