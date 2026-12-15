-- Failing migration test, V2: the second statement is invalid.
ALTER TABLE MIG_FAIL ADD COLUMN NOTE VARCHAR(20);
THIS IS NOT VALID SQL;
