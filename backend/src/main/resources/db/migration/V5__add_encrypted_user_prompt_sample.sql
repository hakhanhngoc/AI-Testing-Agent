-- =============================================================================
-- V5 — Encrypted user-prompt sample on llm_audit (P2-S6 A2)
--
-- Adds a single nullable column that stores up to ~2000 chars of the user
-- prompt that produced this LLM call, encrypted at rest. Encryption is
-- AES-256-GCM performed application-side in `LlmAuditEncryption`; the DB
-- only ever sees ciphertext (or NULL when the key is not configured /
-- the Python emit_audit caller didn't include a sample).
--
-- Why app-side instead of pgcrypto: keeps the encryption key out of the
-- DB session entirely (no risk of leaking via pg_stat_statements or
-- general logs) and means a SQL-level read by an operator returns
-- ciphertext, not plaintext.
--
-- The column is plain TEXT — the ciphertext is base64 of (iv || ct || tag)
-- prefixed with a version marker (e.g. "v1:") so we can rotate the
-- algorithm later without breaking older rows.
-- =============================================================================

ALTER TABLE llm_audit
    ADD COLUMN user_prompt_sample TEXT NULL;

COMMENT ON COLUMN llm_audit.user_prompt_sample IS
    'Encrypted at rest via AES-256-GCM (app-side, NOVA_AUDIT_ENCRYPT_KEY). '
    'Format: "v1:" + base64(iv || ciphertext || tag). NULL when key not '
    'configured or sample not captured by Python emit_audit.';
