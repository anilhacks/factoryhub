-- Lead Numbers of portal sign-ups get their own sequence (D-44): LEAD-SGN-000001, 000002, ...
-- Enquiries and RFQs count in the rfq schema. The shared customer.lead_number_seq is no longer used.
CREATE SEQUENCE customer.signup_lead_seq;

-- Carry on after any LEAD-SGN number already issued, so none is given twice.
SELECT setval('customer.signup_lead_seq', m)
FROM (SELECT max(substring(lead_number FROM 10)::bigint) AS m
      FROM customer.customer
      WHERE lead_number ~ '^LEAD-SGN-[0-9]+$') issued
WHERE m IS NOT NULL;

DROP SEQUENCE customer.lead_number_seq;
