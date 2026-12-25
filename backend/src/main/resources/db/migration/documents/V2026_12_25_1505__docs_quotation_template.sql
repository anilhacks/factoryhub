-- Customer quotation template (ST-18.2, D-55). No vendor name, location or cost ever goes into it (FR-CF-02).
-- {{quotation.lines}} stands on its own line, so each priced part keeps its own line.

INSERT INTO docs.document_template (id, code, name, description, merge_fields, current_version, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000307', 'CUSTOMER_QUOTATION', 'Quotation (customer)',
        'The quotation sent to a client for an enquiry: prices per part, lead times, totals and terms (ST-18.2)',
        'quotation.number,quotation.date,quotation.validUntil,quotation.lines,quotation.partsTotal,quotation.logistics,quotation.subtotal,quotation.gst,quotation.total,quotation.paymentTerms,quotation.deliveryTerms,quotation.notes,customer.legalName,customer.customerNumber,customer.gstin,contact.name,rfq.leadNumber,rfq.title,sales.name,sales.email,factoryhub.legalName,factoryhub.address',
        1, now(), now(), 0);

INSERT INTO docs.document_template_version (id, template_id, version, body, change_note, created_at)
VALUES ('01940000-0000-7000-8000-000000000317', '01940000-0000-7000-8000-000000000307', 1,
$body$# Quotation {{quotation.number}}

{{factoryhub.legalName}}, {{factoryhub.address}}

Date: {{quotation.date}}. Valid until: {{quotation.validUntil}}.

## To
{{customer.legalName}}, Customer ID {{customer.customerNumber}}, GSTIN {{customer.gstin}}
Attention: {{contact.name}}

## Your enquiry
{{rfq.leadNumber}}: {{rfq.title}}

## Prices
Prices are per unit in INR, excluding GST. Lead times run from our receipt of your purchase order.

{{quotation.lines}}

## Totals
- Parts: INR {{quotation.partsTotal}}
- Packing and freight: INR {{quotation.logistics}}
- Total before GST: INR {{quotation.subtotal}}
- GST: INR {{quotation.gst}}
- Total including GST: INR {{quotation.total}}

## Terms
- Payment: {{quotation.paymentTerms}}
- Delivery: {{quotation.deliveryTerms}}
- This quotation is valid until {{quotation.validUntil}}. Parts are made to your drawings as reviewed by factoryHub engineering.

## Notes
{{quotation.notes}}

## How to accept
Accept this quotation, or ask for a revision, in the factoryHub customer portal under RFQs & quotes. Your factoryHub contact: {{sales.name}} ({{sales.email}}).
$body$, 'First version', now());
