ALTER TABLE notificare
    ADD COLUMN memento_minute SMALLINT,
    ADD CONSTRAINT ck_notificare_memento CHECK (
        memento_minute IS NULL OR (tip = 'Memento' AND memento_minute IN (60, 1440))
    ),
    ADD CONSTRAINT uq_notificare_memento UNIQUE (rezervare_id, memento_minute);

CREATE INDEX idx_rezervare_memento ON rezervare (start)
    WHERE stare = 'Aprobata';
