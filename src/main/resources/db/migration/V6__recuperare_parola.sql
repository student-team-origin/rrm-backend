ALTER TABLE utilizator ADD COLUMN parola_temporara BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE provocare_parola (
    utilizator_id BIGINT NOT NULL REFERENCES utilizator(id) ON DELETE CASCADE,
    tip VARCHAR(12) NOT NULL CHECK (tip IN ('RESET', 'INITIAL')),
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    emisa_la TIMESTAMPTZ NOT NULL,
    expira_la TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (utilizator_id, tip)
);
