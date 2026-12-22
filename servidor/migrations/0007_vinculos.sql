-- Códigos para entrar en un móvil escaneando un QR desde una sesión ya abierta (`servidor/src/vincular.rs`).
-- Uno por cuenta como mucho: pedir otro anula el anterior. Como con las sesiones, solo se guarda el SHA-256.

CREATE TABLE vinculos (
    usuario_id  uuid        PRIMARY KEY REFERENCES usuarios (id) ON DELETE CASCADE,
    hash_token  bytea       NOT NULL UNIQUE CHECK (length(hash_token) = 32),
    caduca_en   timestamptz NOT NULL
);
