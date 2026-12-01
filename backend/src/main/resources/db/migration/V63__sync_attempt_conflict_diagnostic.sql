ALTER TABLE sync_attempts
    ADD COLUMN diagnostic_code VARCHAR(60);

ALTER TABLE sync_attempts
    ADD CONSTRAINT ck_sync_attempt_diagnostic_code
    CHECK (
        diagnostic_code IS NULL
        OR failure_code = 'DATA_CONFLICT'
    );
