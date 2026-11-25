-- =============================================================
-- V3: a foto do comprovante fica no próprio banco (bytea).
-- Motivo: o Railway não tem disco permanente sem volume pago à parte, e o banco já tem backup.
-- O navegador reduz a foto antes de enviar (cerca de 200 a 500 KB por comprovante).
-- =============================================================

ALTER TABLE comprovante ALTER COLUMN storage_path DROP NOT NULL;
ALTER TABLE comprovante ADD COLUMN imagem BYTEA;
ALTER TABLE comprovante ADD COLUMN tipo_imagem TEXT;
ALTER TABLE comprovante ADD COLUMN conferencias TEXT;  -- contas que confirmaram o valor, uma por linha

CREATE INDEX ix_comprovante_pendente ON comprovante (criado_em) WHERE status = 'PENDENTE';
