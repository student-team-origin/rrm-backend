ALTER TABLE resursa
    ADD COLUMN pictograma VARCHAR(24) NOT NULL DEFAULT 'Echipament',
    ADD COLUMN imagine_disponibila BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE imagine_resursa (
    resursa_id BIGINT PRIMARY KEY REFERENCES resursa(id) ON DELETE CASCADE,
    tip_media VARCHAR(16) NOT NULL CHECK (tip_media IN ('image/png', 'image/jpeg')),
    continut BYTEA NOT NULL CHECK (octet_length(continut) BETWEEN 1 AND 2097152)
);
