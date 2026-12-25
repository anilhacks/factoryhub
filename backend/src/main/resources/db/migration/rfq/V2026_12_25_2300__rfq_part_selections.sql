-- Configured part selections (material, process …) chosen per part revision (FR-CO-10, D-67).
-- A JSON list of {key, codes, labels, otherText}; the options themselves live in factoryhub.rfq.part-selections.
-- The column is on rfq.part_revision, so its row-level security policy already covers it.
ALTER TABLE rfq.part_revision
    ADD COLUMN selections JSONB NOT NULL DEFAULT '[]'::jsonb;
