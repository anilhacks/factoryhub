-- Document templates (ST-03.4, D-31, D-32): plain text with {{field}} merge fields, rendered to PDF.
-- Every save is a new version; generated documents record the version they used.

CREATE TABLE docs.document_template
(
    id              UUID        NOT NULL PRIMARY KEY,
    code            TEXT        NOT NULL UNIQUE,
    name            TEXT        NOT NULL,
    description     TEXT,
    merge_fields    TEXT        NOT NULL,
    current_version INT         NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    created_by      UUID,
    updated_at      TIMESTAMPTZ NOT NULL,
    updated_by      UUID,
    version         BIGINT      NOT NULL
);

CREATE TABLE docs.document_template_version
(
    id          UUID        NOT NULL PRIMARY KEY,
    template_id UUID        NOT NULL REFERENCES docs.document_template (id),
    version     INT         NOT NULL,
    body        TEXT        NOT NULL,
    change_note TEXT,
    created_at  TIMESTAMPTZ NOT NULL,
    created_by  UUID,
    UNIQUE (template_id, version)
);

-- Placeholder NDA and MSA (D-31): admins replace the wording with the legal text in Settings.
INSERT INTO docs.document_template (id, code, name, description, merge_fields, current_version, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000301', 'CUSTOMER_NDA', 'Mutual NDA (customer)',
        'Mutual non-disclosure agreement sent to a customer before their first RFQ (FR-CO-07)',
        'customer.legalName,customer.companyName,customer.gstin,customer.pan,customer.cin,customer.registeredAddress,customer.leadNumber,signatory.name,signatory.email,factoryhub.legalName,factoryhub.address,agreement.date,agreement.validityYears',
        1, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000302', 'CUSTOMER_MSA', 'Master services agreement (customer)',
        'Master services agreement sent to a customer before their first RFQ (FR-CO-07)',
        'customer.legalName,customer.companyName,customer.gstin,customer.pan,customer.cin,customer.registeredAddress,customer.leadNumber,signatory.name,signatory.email,factoryhub.legalName,factoryhub.address,agreement.date,agreement.validityYears',
        1, now(), now(), 0);

INSERT INTO docs.document_template_version (id, template_id, version, body, change_note, created_at)
VALUES ('01940000-0000-7000-8000-000000000311', '01940000-0000-7000-8000-000000000301', 1,
$body$# Mutual Non-Disclosure Agreement

PLACEHOLDER TEXT - NOT FOR SIGNATURE. An administrator must replace this wording with the agreed legal text in Settings > Templates before agreements are sent to customers.

This agreement is made on {{agreement.date}} between {{factoryhub.legalName}}, {{factoryhub.address}} ("factoryHub"), and {{customer.legalName}}, GSTIN {{customer.gstin}}, PAN {{customer.pan}}, {{customer.registeredAddress}} (the "Customer").

## 1. Confidential information
Drawings, models, specifications, prices and business information that one party shares with the other are confidential.

## 2. Use
Each party uses the other's confidential information only to work together on manufacturing enquiries and orders, and shares it only with people who need it for that purpose and are bound by the same duty.

## 3. Drawings
factoryHub shares customer drawings with manufacturing partners only in anonymised form, identified by a factoryHub reference number.

## 4. Term
This agreement lasts {{agreement.validityYears}} years from the date it is signed.

## Signatures

For {{factoryhub.legalName}}
Name: ____________________    Signature: ____________________    Date: __________

For {{customer.legalName}}
Name: {{signatory.name}}    Signature: ____________________    Date: __________
$body$, 'Placeholder created with the template feature', now()),
       ('01940000-0000-7000-8000-000000000312', '01940000-0000-7000-8000-000000000302', 1,
$body$# Master Services Agreement

PLACEHOLDER TEXT - NOT FOR SIGNATURE. An administrator must replace this wording with the agreed legal text in Settings > Templates before agreements are sent to customers.

This agreement is made on {{agreement.date}} between {{factoryhub.legalName}}, {{factoryhub.address}} ("factoryHub"), and {{customer.legalName}}, GSTIN {{customer.gstin}}, {{customer.registeredAddress}} (the "Customer"), reference {{customer.leadNumber}}.

## 1. Services
factoryHub arranges the manufacture of parts to the Customer's drawings through qualified manufacturing partners, with quality checks at agreed hold points.

## 2. Orders
Each order is placed against a quotation the Customer has approved. The quotation states price, delivery, inspection and payment terms.

## 3. Quality
Parts are inspected as agreed in the quality assurance plan of each order before dispatch.

## 4. Payment
The Customer pays according to the payment terms on its account and on each quotation.

## 5. Term
This agreement lasts {{agreement.validityYears}} years from the date it is signed.

## Signatures

For {{factoryhub.legalName}}
Name: ____________________    Signature: ____________________    Date: __________

For {{customer.legalName}}
Name: {{signatory.name}}    Signature: ____________________    Date: __________
$body$, 'Placeholder created with the template feature', now());
