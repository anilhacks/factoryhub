-- Vendor agreement templates (FR-VO-14, D-36): placeholders that admins replace with the legal text.

INSERT INTO docs.document_template (id, code, name, description, merge_fields, current_version, created_at, updated_at, version)
VALUES ('01940000-0000-7000-8000-000000000303', 'VENDOR_NDA', 'Mutual NDA (vendor)',
        'Mutual non-disclosure agreement a vendor signs before seeing any drawing (FR-VO-14)',
        'vendor.legalName,vendor.companyName,vendor.gstin,vendor.pan,vendor.factoryAddress,signatory.name,signatory.email,factoryhub.legalName,factoryhub.address,agreement.date,agreement.validityYears',
        1, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000304', 'VENDOR_SLA', 'Service level agreement (vendor)',
        'Delivery, quality and communication levels the vendor commits to (FR-VO-14)',
        'vendor.legalName,vendor.companyName,vendor.gstin,vendor.pan,vendor.factoryAddress,signatory.name,signatory.email,factoryhub.legalName,factoryhub.address,agreement.date,agreement.validityYears',
        1, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000305', 'VENDOR_QAP', 'Quality assurance plan (vendor)',
        'General quality assurance plan: inspection stages and records (FR-VO-14)',
        'vendor.legalName,vendor.companyName,vendor.gstin,vendor.pan,vendor.factoryAddress,signatory.name,signatory.email,factoryhub.legalName,factoryhub.address,agreement.date,agreement.validityYears',
        1, now(), now(), 0),
       ('01940000-0000-7000-8000-000000000306', 'VENDOR_CONFIDENTIALITY', 'Vendor confidentiality policy',
        'Policy on handling drawings and customer information (FR-VO-14, FR-CF-01)',
        'vendor.legalName,vendor.companyName,vendor.gstin,vendor.pan,vendor.factoryAddress,signatory.name,signatory.email,factoryhub.legalName,factoryhub.address,agreement.date,agreement.validityYears',
        1, now(), now(), 0);

INSERT INTO docs.document_template_version (id, template_id, version, body, change_note, created_at)
VALUES ('01940000-0000-7000-8000-000000000313', '01940000-0000-7000-8000-000000000303', 1,
$body$# Mutual Non-Disclosure Agreement

PLACEHOLDER TEXT - NOT FOR SIGNATURE. An administrator must replace this wording with the agreed legal text in Settings > Document templates before agreements are sent to vendors.

This agreement is made on {{agreement.date}} between {{factoryhub.legalName}}, {{factoryhub.address}} ("factoryHub"), and {{vendor.legalName}}, GSTIN {{vendor.gstin}}, PAN {{vendor.pan}}, with its factory at {{vendor.factoryAddress}} (the "Vendor").

## 1. Confidential information
Drawings, models, specifications, quantities, prices and business information that factoryHub shares with the Vendor are confidential.

## 2. Anonymised drawings
The Vendor receives drawings only in anonymised form, identified by a factoryHub reference number. The Vendor will not try to find out who the end customer is and will not contact any end customer directly.

## 3. Use
The Vendor uses confidential information only to quote for and make the parts factoryHub orders, and shares it only with employees who need it and are bound by the same duty.

## 4. Term
This agreement lasts {{agreement.validityYears}} years from the date it is signed. The duty of confidentiality continues after it ends.

## Signatures
For factoryHub: ____________________   Date: ____________

For the Vendor: {{signatory.name}} ({{signatory.email}})   Signature: ____________________   Date: ____________
$body$, 'Placeholder text', now()),
       ('01940000-0000-7000-8000-000000000314', '01940000-0000-7000-8000-000000000304', 1,
$body$# Service Level Agreement

PLACEHOLDER TEXT - NOT FOR SIGNATURE. An administrator must replace this wording with the agreed legal text in Settings > Document templates before agreements are sent to vendors.

This agreement is made on {{agreement.date}} between {{factoryhub.legalName}}, {{factoryhub.address}} ("factoryHub"), and {{vendor.legalName}}, GSTIN {{vendor.gstin}}, PAN {{vendor.pan}}, with its factory at {{vendor.factoryAddress}} (the "Vendor").

## 1. Delivery
The Vendor delivers each purchase order by the committed date and reports any risk to the date as soon as it is known.

## 2. Quality
Parts meet the drawing and the agreed quality assurance plan. Parts that fail inspection are reworked or replaced at the Vendor's cost.

## 3. Progress updates
The Vendor updates production progress in the factoryHub portal at the agreed milestones.

## 4. Payment
factoryHub pays the Vendor on the payment terms in the agreed rate card, independent of when the end customer pays.

## 5. Term
This agreement lasts {{agreement.validityYears}} years from the date it is signed.

## Signatures
For factoryHub: ____________________   Date: ____________

For the Vendor: {{signatory.name}} ({{signatory.email}})   Signature: ____________________   Date: ____________
$body$, 'Placeholder text', now()),
       ('01940000-0000-7000-8000-000000000315', '01940000-0000-7000-8000-000000000305', 1,
$body$# Quality Assurance Plan

PLACEHOLDER TEXT - NOT FOR SIGNATURE. An administrator must replace this wording with the agreed legal text in Settings > Document templates before agreements are sent to vendors.

This agreement is made on {{agreement.date}} between {{factoryhub.legalName}}, {{factoryhub.address}} ("factoryHub"), and {{vendor.legalName}}, GSTIN {{vendor.gstin}}, PAN {{vendor.pan}}, with its factory at {{vendor.factoryAddress}} (the "Vendor").

## 1. Inspection stages
- Raw material check with mill test certificates
- In-process inspection at the hold points named in the order's QAP
- Final inspection before dispatch, witnessed by factoryHub or its inspector where the order requires it

## 2. Measuring equipment
Instruments used for inspection are calibrated, with valid calibration records.

## 3. Records
The Vendor uploads inspection reports and certificates in the factoryHub portal for each order.

## 4. Non-conformance
Any non-conformance is reported to factoryHub at once; parts are not dispatched until factoryHub decides.

## Signatures
For factoryHub: ____________________   Date: ____________

For the Vendor: {{signatory.name}} ({{signatory.email}})   Signature: ____________________   Date: ____________
$body$, 'Placeholder text', now()),
       ('01940000-0000-7000-8000-000000000316', '01940000-0000-7000-8000-000000000306', 1,
$body$# Vendor Confidentiality Policy

PLACEHOLDER TEXT - NOT FOR SIGNATURE. An administrator must replace this wording with the agreed legal text in Settings > Document templates before agreements are sent to vendors.

This agreement is made on {{agreement.date}} between {{factoryhub.legalName}}, {{factoryhub.address}} ("factoryHub"), and {{vendor.legalName}}, GSTIN {{vendor.gstin}}, PAN {{vendor.pan}}, with its factory at {{vendor.factoryAddress}} (the "Vendor").

## 1. Drawings
Drawings are kept only on systems and in places with controlled access, are not copied beyond what production needs, and are deleted or returned when the order is complete.

## 2. No direct contact
The Vendor does not contact factoryHub's customers, and does not mark parts, packaging or documents with anything other than the factoryHub reference number.

## 3. Staff
Everyone at the Vendor who handles factoryHub work is told about this policy.

## 4. Breach
A breach of this policy may lead to suspension or removal from the factoryHub vendor network.

## Signatures
For factoryHub: ____________________   Date: ____________

For the Vendor: {{signatory.name}} ({{signatory.email}})   Signature: ____________________   Date: ____________
$body$, 'Placeholder text', now());
