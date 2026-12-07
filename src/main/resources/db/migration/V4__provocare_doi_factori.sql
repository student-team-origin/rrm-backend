CREATE TABLE provocare_doi_factori (
    token_hash      VARCHAR(64) PRIMARY KEY,
    utilizator_id   BIGINT NOT NULL REFERENCES utilizator(id) ON DELETE CASCADE,
    expira_la       TIMESTAMPTZ NOT NULL,
    esecuri         INTEGER NOT NULL DEFAULT 0 CHECK (esecuri BETWEEN 0 AND 5),
    cod_email_hash  VARCHAR(64)
);

CREATE INDEX idx_provocare_doi_factori_utilizator
    ON provocare_doi_factori (utilizator_id, expira_la);

ALTER TABLE utilizator ADD COLUMN ultim_pas_totp BIGINT;
