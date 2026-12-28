ALTER TABLE attendances
    DROP CONSTRAINT IF EXISTS attendances_status_check;

ALTER TABLE attendances
    ADD CONSTRAINT attendances_status_check
        CHECK (status IN ('GOING', 'MAYBE', 'NOT_GOING'));
