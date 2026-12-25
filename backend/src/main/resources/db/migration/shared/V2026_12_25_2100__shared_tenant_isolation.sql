-- Tenant isolation in the database (ST-28.3, D-63). The API works as factoryhub_app, which owns nothing, so these
-- row-level security policies apply to it; migrations run as the owner (factoryhub) and are not affected.
-- Every connection the API takes is tagged by TenantConnections:
--   app.all_tenants = on   staff, sign-in and registration, scheduled jobs and events (the app checks access)
--   app.tenant_id   = …    a customer's or vendor's own company, with app.all_tenants = off
-- A customer or vendor session therefore sees only its own company's rows, and of the other side only what the
-- process needs: invited vendors see the RFQ, its parts and anonymised files; a vendor sees the orders it has a PO on.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'factoryhub_app') THEN
        RAISE EXCEPTION 'Role factoryhub_app is missing: run docker/postgres/create-factoryhub-db.sql as postgres first';
    END IF;
END
$$;

-- ---- Privileges --------------------------------------------------------------------------------------------
DO $$
DECLARE
    s TEXT;
BEGIN
    FOREACH s IN ARRAY ARRAY ['iam', 'customer', 'vendor', 'field_audit', 'rfq', 'anon', 'quote', 'orders', 'prod',
        'quality', 'logistics', 'finance', 'docs', 'wf', 'notify', 'report']
    LOOP
        EXECUTE format('GRANT USAGE ON SCHEMA %I TO factoryhub_app', s);
        EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA %I TO factoryhub_app', s);
        EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA %I TO factoryhub_app', s);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO factoryhub_app', s);
        EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA %I GRANT USAGE, SELECT ON SEQUENCES TO factoryhub_app', s);
    END LOOP;
END
$$;

-- The audit trail is append-only for the API (NFR, CLAUDE.md): read and add, never change or delete.
GRANT USAGE ON SCHEMA audit_log TO factoryhub_app;
GRANT SELECT, INSERT ON ALL TABLES IN SCHEMA audit_log TO factoryhub_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA audit_log GRANT SELECT, INSERT ON TABLES TO factoryhub_app;

-- ---- Who is asking ----------------------------------------------------------------------------------------
CREATE FUNCTION public.app_all_tenants() RETURNS BOOLEAN
    LANGUAGE sql STABLE AS
$$ SELECT coalesce(current_setting('app.all_tenants', true), 'off') = 'on' $$;

CREATE FUNCTION public.app_tenant() RETURNS UUID
    LANGUAGE sql STABLE AS
$$ SELECT nullif(current_setting('app.tenant_id', true), '')::uuid $$;

-- Cross-table checks run as the owner (SECURITY DEFINER), so policies do not recurse into each other.
CREATE FUNCTION public.app_rfq_of_customer(p_rfq UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM rfq.rfq r WHERE r.id = p_rfq AND r.customer_id = public.app_tenant()) $$;

CREATE FUNCTION public.app_rfq_visible(p_rfq UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT public.app_rfq_of_customer(p_rfq)
       OR EXISTS (SELECT 1 FROM quote.vendor_invite i WHERE i.rfq_id = p_rfq AND i.vendor_id = public.app_tenant()) $$;

CREATE FUNCTION public.app_part_visible(p_part UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT public.app_rfq_visible((SELECT p.rfq_id FROM rfq.part p WHERE p.id = p_part)) $$;

CREATE FUNCTION public.app_revision_visible(p_revision UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT public.app_part_visible((SELECT r.part_id FROM rfq.part_revision r WHERE r.id = p_revision)) $$;

CREATE FUNCTION public.app_query_of_customer(p_query UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT public.app_rfq_of_customer((SELECT q.rfq_id FROM rfq.query q WHERE q.id = p_query)) $$;

CREATE FUNCTION public.app_invite_visible(p_invite UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM quote.vendor_invite i WHERE i.id = p_invite
                  AND (i.vendor_id = public.app_tenant() OR public.app_rfq_of_customer(i.rfq_id))) $$;

CREATE FUNCTION public.app_vendor_quote_visible(p_quote UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT public.app_invite_visible((SELECT q.invite_id FROM quote.vendor_quote q WHERE q.id = p_quote)) $$;

CREATE FUNCTION public.app_quotation_of_customer(p_quotation UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM quote.quotation q WHERE q.id = p_quotation AND q.customer_id = public.app_tenant()) $$;

CREATE FUNCTION public.app_order_of_customer(p_order UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM orders.sales_order o WHERE o.id = p_order AND o.customer_id = public.app_tenant()) $$;

CREATE FUNCTION public.app_order_of_vendor(p_order UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM orders.vendor_po v WHERE v.order_id = p_order AND v.vendor_id = public.app_tenant()) $$;

CREATE FUNCTION public.app_po_visible(p_po UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM orders.vendor_po v WHERE v.id = p_po
                  AND (v.vendor_id = public.app_tenant() OR public.app_order_of_customer(v.order_id))) $$;

CREATE FUNCTION public.app_audit_of_vendor(p_audit UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM field_audit.audit a WHERE a.id = p_audit AND a.vendor_id = public.app_tenant()) $$;

CREATE FUNCTION public.app_sample_job_of_vendor(p_job UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT public.app_audit_of_vendor((SELECT j.audit_id FROM field_audit.sample_job j WHERE j.id = p_job)) $$;

CREATE FUNCTION public.app_rate_card_of_vendor(p_card UUID) RETURNS BOOLEAN
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS
$$ SELECT EXISTS (SELECT 1 FROM vendor.rate_card c WHERE c.id = p_card AND c.vendor_id = public.app_tenant()) $$;

-- ---- Policies: one per table, the same rule for reading and writing -----------------------------------------
CREATE PROCEDURE public.app_isolate(p_table REGCLASS, p_rule TEXT)
    LANGUAGE plpgsql AS
$$
BEGIN
    EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', p_table);
    EXECUTE format('CREATE POLICY tenant_isolation ON %s TO factoryhub_app USING (public.app_all_tenants() OR (%s)) '
                   'WITH CHECK (public.app_all_tenants() OR (%s))', p_table, p_rule, p_rule);
END
$$;

-- Customer
CALL public.app_isolate('customer.customer', 'id = public.app_tenant()');
CALL public.app_isolate('customer.agreement', 'customer_id = public.app_tenant()');
CALL public.app_isolate('customer.assignment_history', 'customer_id = public.app_tenant()');
CALL public.app_isolate('customer.customer_address', 'customer_id = public.app_tenant()');
CALL public.app_isolate('customer.customer_contact', 'customer_id = public.app_tenant()');
CALL public.app_isolate('customer.customer_status_history', 'customer_id = public.app_tenant()');
CALL public.app_isolate('customer.kyc_document', 'customer_id = public.app_tenant()');
CALL public.app_isolate('customer.needs_profile', 'customer_id = public.app_tenant()');

-- Vendor (masters such as tiers, skill tags and document requirements stay open)
CALL public.app_isolate('vendor.vendor', 'id = public.app_tenant()');
CALL public.app_isolate('vendor.agreement', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('vendor.machine', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('vendor.rate_card', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('vendor.rate_card_line', 'public.app_rate_card_of_vendor(rate_card_id)');
CALL public.app_isolate('vendor.vendor_contact', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('vendor.vendor_document', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('vendor.vendor_skill', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('vendor.vendor_status_history', 'vendor_id = public.app_tenant()');

-- Field audit (the vendor's own audits)
CALL public.app_isolate('field_audit.audit', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('field_audit.capa', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('field_audit.audit_score', 'public.app_audit_of_vendor(audit_id)');
CALL public.app_isolate('field_audit.certificate', 'public.app_audit_of_vendor(audit_id)');
CALL public.app_isolate('field_audit.evidence_photo', 'public.app_audit_of_vendor(audit_id)');
CALL public.app_isolate('field_audit.machine_check', 'public.app_audit_of_vendor(audit_id)');
CALL public.app_isolate('field_audit.sample_job', 'public.app_audit_of_vendor(audit_id)');
CALL public.app_isolate('field_audit.measurement', 'public.app_sample_job_of_vendor(sample_job_id)');

-- RFQs: the client; invited vendors see the RFQ, its parts and the anonymised files only
CALL public.app_isolate('rfq.rfq', 'customer_id = public.app_tenant() OR public.app_rfq_visible(id)');
CALL public.app_isolate('rfq.part', 'public.app_rfq_visible(rfq_id)');
CALL public.app_isolate('rfq.part_revision', 'public.app_part_visible(part_id)');
CALL public.app_isolate('rfq.revision_file', 'public.app_revision_visible(revision_id)');
CALL public.app_isolate('rfq.part_review', 'public.app_part_visible(part_id)');
CALL public.app_isolate('rfq.rfq_status_history', 'public.app_rfq_of_customer(rfq_id)');
CALL public.app_isolate('rfq.query', 'public.app_rfq_of_customer(rfq_id)');
CALL public.app_isolate('rfq.query_message', 'public.app_query_of_customer(query_id)');
CALL public.app_isolate('anon.anonymised_file', 'public.app_rfq_visible(rfq_id)');
CALL public.app_isolate('anon.ref_number', 'public.app_rfq_visible(rfq_id)');
CALL public.app_isolate('anon.release', 'public.app_rfq_visible(rfq_id)');

-- Vendor quoting and the client's quotation
CALL public.app_isolate('quote.vendor_invite', 'vendor_id = public.app_tenant() OR public.app_rfq_of_customer(rfq_id)');
CALL public.app_isolate('quote.vendor_quote', 'public.app_invite_visible(invite_id)');
CALL public.app_isolate('quote.vendor_quote_line', 'public.app_vendor_quote_visible(quote_id)');
CALL public.app_isolate('quote.vendor_download', 'vendor_id = public.app_tenant()');
CALL public.app_isolate('quote.part_selection', 'public.app_rfq_of_customer(rfq_id)');
CALL public.app_isolate('quote.quotation', 'customer_id = public.app_tenant()');
CALL public.app_isolate('quote.quotation_line', 'public.app_quotation_of_customer(quotation_id)');
CALL public.app_isolate('quote.activity', 'public.app_rfq_of_customer(rfq_id)');
CALL public.app_isolate('quote.lost_enquiry', 'public.app_rfq_of_customer(rfq_id)');

-- Orders, vendor POs and production: the client, and each vendor for its own PO
CALL public.app_isolate('orders.sales_order', 'customer_id = public.app_tenant() OR public.app_order_of_vendor(id)');
CALL public.app_isolate('orders.order_line', 'vendor_id = public.app_tenant() OR public.app_order_of_customer(order_id)');
CALL public.app_isolate('orders.vendor_po', 'vendor_id = public.app_tenant() OR public.app_order_of_customer(order_id)');
CALL public.app_isolate('orders.vendor_po_line', 'public.app_po_visible(vendor_po_id)');
CALL public.app_isolate('orders.vendor_po_file', 'public.app_po_visible(vendor_po_id)');
CALL public.app_isolate('prod.stage_plan', 'public.app_po_visible(vendor_po_id)');
CALL public.app_isolate('prod.stage_update', 'public.app_po_visible(vendor_po_id)');

-- Files: the company's own, and the anonymised drawings vendors work from
CALL public.app_isolate('docs.file', 'tenant_id = public.app_tenant() OR purpose = ''ANONYMISED_DRAWING''');

GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA public TO factoryhub_app;
