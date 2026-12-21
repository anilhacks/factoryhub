-- One schema per backend module (architecture: "Modules own their data").
-- Other modules never join across schemas; they use the owning module's service or events.

CREATE SCHEMA IF NOT EXISTS iam;        -- Identity & access
CREATE SCHEMA IF NOT EXISTS customer;   -- Customer
CREATE SCHEMA IF NOT EXISTS vendor;     -- Vendor
CREATE SCHEMA IF NOT EXISTS field_audit; -- Field audit (not "audit", to avoid confusion with audit_log)
CREATE SCHEMA IF NOT EXISTS rfq;        -- RFQ & engineering
CREATE SCHEMA IF NOT EXISTS anon;       -- Anonymisation
CREATE SCHEMA IF NOT EXISTS quote;      -- Quotation
CREATE SCHEMA IF NOT EXISTS orders;     -- Order ("order" is a reserved SQL word)
CREATE SCHEMA IF NOT EXISTS prod;       -- Production tracking
CREATE SCHEMA IF NOT EXISTS quality;    -- Quality & inspection
CREATE SCHEMA IF NOT EXISTS logistics;  -- Logistics
CREATE SCHEMA IF NOT EXISTS finance;    -- Finance & payments
CREATE SCHEMA IF NOT EXISTS docs;       -- Documents & e-sign
CREATE SCHEMA IF NOT EXISTS wf;         -- Workflow engine (also holds the event outbox)
CREATE SCHEMA IF NOT EXISTS notify;     -- Notification
CREATE SCHEMA IF NOT EXISTS report;     -- Reporting views
CREATE SCHEMA IF NOT EXISTS audit_log;  -- Immutable audit trail (append-only)
