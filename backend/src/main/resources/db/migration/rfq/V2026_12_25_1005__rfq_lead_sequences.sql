-- Lead Numbers of Sales enquiries (LEAD-ENQ-) and portal RFQs (LEAD-RFQ-) each count from 1 (D-44).
CREATE SEQUENCE rfq.enquiry_lead_seq;
CREATE SEQUENCE rfq.rfq_lead_seq;

-- Carry on after any number already issued with the same prefix, so none is given twice.
SELECT setval('rfq.enquiry_lead_seq', m)
FROM (SELECT max(substring(lead_number FROM 10)::bigint) AS m
      FROM rfq.rfq
      WHERE lead_number ~ '^LEAD-ENQ-[0-9]+$') issued
WHERE m IS NOT NULL;

SELECT setval('rfq.rfq_lead_seq', m)
FROM (SELECT max(substring(lead_number FROM 10)::bigint) AS m
      FROM rfq.rfq
      WHERE lead_number ~ '^LEAD-RFQ-[0-9]+$') issued
WHERE m IS NOT NULL;
