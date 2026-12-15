-- Failing migration test, V1: the table exists afterwards.
CREATE TABLE MIG_FAIL (
  ID INT NOT NULL,
  PRIMARY KEY (ID)
);
