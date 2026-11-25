-- =============================================================
-- V2: cadastro de contas e famílias com código de convite
-- =============================================================

-- Código que a segunda pessoa usa para entrar na família (6 caracteres, sem 0/O/1/I)
ALTER TABLE familia ADD COLUMN codigo_convite CHAR(6);

UPDATE familia
   SET codigo_convite = upper(substr(md5(random()::text || id::text), 1, 6))
 WHERE codigo_convite IS NULL;

ALTER TABLE familia ALTER COLUMN codigo_convite SET NOT NULL;
ALTER TABLE familia ADD CONSTRAINT uq_familia_codigo_convite UNIQUE (codigo_convite);

-- No máximo duas pessoas por família (o acerto e a divisão são do casal).
-- O serviço já bloqueia a família com FOR UPDATE antes de contar; o gatilho é a última defesa.
CREATE FUNCTION fn_limite_familia() RETURNS TRIGGER AS $$
BEGIN
    IF (SELECT COUNT(*) FROM pessoa WHERE familia_id = NEW.familia_id) >= 2 THEN
        RAISE EXCEPTION 'A família % já tem duas pessoas', NEW.familia_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tg_limite_familia
    BEFORE INSERT ON pessoa
    FOR EACH ROW EXECUTE FUNCTION fn_limite_familia();
