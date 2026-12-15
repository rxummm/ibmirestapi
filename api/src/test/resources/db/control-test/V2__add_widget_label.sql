-- Test migration V2: add a column (safe to repeat).
ALTER TABLE MIG_WIDGET ADD COLUMN LABEL VARCHAR(20);
