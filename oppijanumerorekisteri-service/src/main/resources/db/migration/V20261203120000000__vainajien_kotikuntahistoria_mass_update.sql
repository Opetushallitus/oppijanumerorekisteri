ALTER TABLE kotikunta_historia_mass_update
    ADD COLUMN ajo text NOT NULL DEFAULT 'OPHYK-69',
    ADD COLUMN status text,
    DROP CONSTRAINT kotikunta_historia_mass_update_pkey;

-- A row without henkilo_id records the run itself, including an empty run.
ALTER TABLE kotikunta_historia_mass_update
    ALTER COLUMN henkilo_id DROP NOT NULL,
    ADD UNIQUE NULLS NOT DISTINCT (ajo, henkilo_id),
    ADD CHECK (
        (ajo = 'OPHYK-69' AND henkilo_id IS NOT NULL AND status IS NULL)
        OR (
            ajo <> 'OPHYK-69' AND status IS NOT NULL AND (
                (henkilo_id IS NULL AND status IN ('RUNNING', 'COMPLETED'))
                OR
                (henkilo_id IS NOT NULL AND status IN ('PENDING', 'UPDATED', 'MISSING', 'NO_HISTORY', 'INVALID', 'SKIPPED'))
            )
        )
    );
