-- Test only (FutureMigrationToleranceIT): a migration that a newer release has applied and the
-- release under test does not know. It only adds, as every real migration must (decision 0024).
CREATE TABLE future_migration_marker (id integer PRIMARY KEY);
