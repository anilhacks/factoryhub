# factoryHub demo / UAT on a GCP spot VM

Decision D-74. One spot VM runs everything in containers. It is for demos and user acceptance testing only:
production stays on AWS Mumbai as described in the architecture.

| | |
|---|---|
| Project | `project-e0a664a8-57f7-421d-b43` (gcloud default) |
| VM | `factoryhub-demo`, e2-standard-4 (4 vCPU, 16 GB), Spot, Debian 12, zone asia-south1-a (Mumbai), 30 GB disk |
| Address | static IP `factoryhub-demo-ip`; app at `https://<ip-with-dashes>.sslip.io`, files at `https://files.<same>` |
| Firewall | `factoryhub-demo-web`: tcp 80, 443 and udp 443 to tag `factoryhub-demo`; SSH through the project's `default-allow-ssh` |

## What runs on the VM

`compose.yaml` in `/opt/factoryhub/deploy/gcp`:

- **web**: Caddy with the built web app. It gets Let's Encrypt certificates itself and sends `/api/*` to the API.
  Only the REST API is public (no actuator, OpenAPI document or Swagger UI).
- **api**: the Spring Boot API with the `demo` profile (`backend/src/main/resources/application-demo.yml`).
- **postgres** (16), **redis** (8) and **storage** (RustFS, S3-compatible): no ports published, data in Docker
  volumes on the boot disk.

Secrets (database passwords, storage keys, the TOTP encryption key) are generated on the VM the first time
`setup-vm.sh` runs, in `/opt/factoryhub/deploy/gcp/.env` (root only). They never leave the VM.

## Commands (from the repo root, in Git Bash)

```bash
deploy/gcp/deploy.sh push     # copy the current working tree, rebuild and restart (about 5 minutes)
deploy/gcp/deploy.sh status   # VM state and the app URL
deploy/gcp/deploy.sh mail     # fake emails and SMS of the last 24 h; `mail 2 someone@x.com` filters
deploy/gcp/deploy.sh start    # after a preemption
deploy/gcp/deploy.sh stop     # stop paying for the VM (disk and IP are still billed)
deploy/gcp/deploy.sh ssh
```

`push` sends the working tree as it is, committed or not, without `node_modules`, build output or `.env` files.
Flyway migrates the database when the API starts, as it does locally.

## Things to know

- **Spot VM.** Google may stop it at any time with about 30 seconds' notice. Data stays on the disk. Start it with
  `deploy.sh start`; all containers come back by themselves. Nobody is signed out for long: the API signs access
  tokens with a key made at start-up, but refresh tokens are in the database, so the app picks up again.
- **Email through Brevo (D-76), SMS fake.** Run `deploy/gcp/deploy.sh email` once: it asks for the SMTP login, the
  SMTP key (Brevo: *SMTP & API > SMTP keys*), the sender address (must be a sender or domain verified in Brevo) and
  optionally one test inbox to receive every email. They are stored only in `/opt/factoryhub/deploy/gcp/.env` on the
  VM and the API is restarted. Mail to test addresses (`*.example`, `*.local`, as the demo accounts have) is never
  sent, only logged. `deploy.sh mail` shows logged messages and one line per email sent or failed. Until the key is
  set, and for SMS always, messages are only written to the API log.
- **No sign-in codes (D-75).** The demo runs with `FACTORYHUB_SECOND_FACTOR_ENABLED=false`: email and password are
  enough, for every role (no email/SMS code, no authenticator app). To turn codes back on, add
  `FACTORYHUB_SECOND_FACTOR_ENABLED=true` to the API environment in `compose.yaml` and run `deploy.sh push`; codes
  then have to be read with `deploy.sh mail`. Never turn it off in production.
- **No developer sign-in.** `/dev-sign-in` needs the local profile; everyone signs in with email and password.
- **Demo data.** The demo database is a copy of a local one filled by `tools/seed-test-data.mjs` (customers and
  vendors in every onboarding status, site and technical audits) and `tools/seed-demo-flow.mjs` (staff for every
  back-office role, and RFQs, quotations, orders, vendor POs, QAPs, inspections, NCRs, QC packs, payments and
  shipments in every status). Account emails follow the status, e.g. `active-verified-partner-1@customer.example`,
  `approved-active-vendor-1@vendor.example`, `sales@staff.example`; System Admin `admin@factoryhub.local`. The test
  accounts use the local test password; the System Admin has its own demo password, handed out separately (not in
  the repository).
- **Copying data to the VM.** `pg_dump -Fc` of the local `factoryhub` database and an `aws s3 sync` of the four
  `factoryhub-*` buckets, restored on the VM with `pg_restore --clean` as `postgres` and synced into the `storage`
  container. Set a demo password hash afterwards and clear `totp_secret_enc` (the VM has its own encryption key).
- **Backups.** None yet. For data worth keeping, add a disk snapshot schedule to the VM's boot disk.
- **Not production.** One VM, no high availability, fake providers, in-memory signing key, `sslip.io` host name.

## Removing it

```bash
gcloud compute instances delete factoryhub-demo --zone asia-south1-a
gcloud compute addresses delete factoryhub-demo-ip --region asia-south1
gcloud compute firewall-rules delete factoryhub-demo-web
```
