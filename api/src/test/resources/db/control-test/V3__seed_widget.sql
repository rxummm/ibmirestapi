-- Test migration V3: runs once; a re-execution would violate the primary key.
INSERT INTO MIG_WIDGET (ID, LABEL) VALUES (2, 'two');
