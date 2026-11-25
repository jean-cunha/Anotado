-- =============================================================
-- Controle de Gastos Familiares - Etapa 1 - Modelo de dados
-- PostgreSQL (Supabase). Valores em centavos (BIGINT).
-- =============================================================


-- ---------- Família e pessoas ----------

CREATE TABLE familia (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nome       TEXT NOT NULL,
    criado_em  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE pessoa (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    familia_id  UUID NOT NULL REFERENCES familia(id),
    nome        TEXT NOT NULL,
    email       TEXT NOT NULL UNIQUE,
    senha_hash  TEXT NOT NULL,                -- BCrypt
    criado_em   TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (id, familia_id)                   -- permite FK composta (garante mesma família)
);

-- ---------- Categorias e sugestão ----------

CREATE TABLE categoria (
    id    SMALLINT PRIMARY KEY,
    nome  TEXT NOT NULL UNIQUE
);

INSERT INTO categoria (id, nome) VALUES
    (1, 'Supermercado'), (2, 'Moradia'), (3, 'Transporte'),
    (4, 'Saúde'), (5, 'Lazer'), (6, 'Outros');

-- Palavras-chave procuradas no texto do comprovante (passo 2 da sugestão)
CREATE TABLE categoria_palavra (
    categoria_id  SMALLINT NOT NULL REFERENCES categoria(id),
    termo         TEXT NOT NULL,              -- maiúsculo, sem acento
    PRIMARY KEY (categoria_id, termo)
);

INSERT INTO categoria_palavra (categoria_id, termo) VALUES
    (1, 'SUPERMERCADO'), (1, 'MERCADO'), (1, 'ATACAREJO'), (1, 'ATACADAO'),
    (1, 'HORTIFRUTI'), (1, 'SACOLAO'), (1, 'PADARIA'), (1, 'ACOUGUE'),
    (2, 'ALUGUEL'), (2, 'CONDOMINIO'), (2, 'ENERGIA'), (2, 'CEMIG'),
    (2, 'COPASA'), (2, 'INTERNET'), (2, 'GAS'), (2, 'MATERIAL DE CONSTRUCAO'),
    (3, 'POSTO'), (3, 'COMBUSTIVEL'), (3, 'GASOLINA'), (3, 'ETANOL'),
    (3, 'ESTACIONAMENTO'), (3, 'PEDAGIO'), (3, 'UBER'),
    (4, 'FARMACIA'), (4, 'DROGARIA'), (4, 'DROGASIL'), (4, 'CLINICA'),
    (4, 'LABORATORIO'), (4, 'HOSPITAL'), (4, 'ODONTO'),
    (5, 'CINEMA'), (5, 'TEATRO'), (5, 'RESTAURANTE'), (5, 'LANCHONETE'),
    (5, 'PIZZARIA'), (5, 'BAR'), (5, 'INGRESSO');

-- Memória da família: estabelecimento -> categoria confirmada (passo 1 da sugestão)
CREATE TABLE estabelecimento_categoria (
    familia_id     UUID NOT NULL REFERENCES familia(id),
    chave          TEXT NOT NULL,             -- CNPJ (14 dígitos) ou nome normalizado
    categoria_id   SMALLINT NOT NULL REFERENCES categoria(id),
    atualizado_em  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (familia_id, chave)
);

-- ---------- Comprovantes (foto + resultado do OCR) ----------

CREATE TABLE comprovante (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    familia_id             UUID NOT NULL REFERENCES familia(id),
    enviado_por            UUID NOT NULL,
    storage_path           TEXT NOT NULL,     -- familia/{familia_id}/{id}.jpg (bucket privado)
    hash_sha256            CHAR(64) NOT NULL,
    texto_ocr              TEXT,
    valor_lido_centavos    BIGINT CHECK (valor_lido_centavos > 0),
    confianca              TEXT NOT NULL CHECK (confianca IN ('ALTA', 'MEDIA', 'NENHUMA')),
    data_lida              DATE,
    estabelecimento_lido   TEXT,
    cnpj_lido              CHAR(14),
    chave_nfce             CHAR(44),
    categoria_sugerida_id  SMALLINT REFERENCES categoria(id),
    motivo_sugestao        TEXT,              -- ex.: 'palavra SUPERMERCADO'
    status                 TEXT NOT NULL DEFAULT 'PENDENTE'
                           CHECK (status IN ('PENDENTE', 'CONFIRMADO', 'DESCARTADO')),
    criado_em              TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (enviado_por, familia_id) REFERENCES pessoa(id, familia_id)
);

CREATE INDEX ix_comprovante_hash  ON comprovante (familia_id, hash_sha256);
CREATE INDEX ix_comprovante_chave ON comprovante (familia_id, chave_nfce) WHERE chave_nfce IS NOT NULL;

-- ---------- Despesas e parcelas ----------

CREATE TABLE despesa (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    familia_id       UUID NOT NULL REFERENCES familia(id),
    descricao        TEXT NOT NULL,
    valor_centavos   BIGINT NOT NULL CHECK (valor_centavos > 0),
    data_compra      DATE NOT NULL,           -- define o mês (sem fuso)
    categoria_id     SMALLINT NOT NULL REFERENCES categoria(id),
    tipo             TEXT NOT NULL CHECK (tipo IN ('CASA', 'PESSOAL')),
    dividir          BOOLEAN NOT NULL DEFAULT FALSE,
    modo_divisao     TEXT CHECK (modo_divisao IN ('IGUAL', 'PERCENTUAL')),
    pagador_id       UUID NOT NULL,
    dono_id          UUID,                    -- só em despesa PESSOAL
    estabelecimento  TEXT,
    origem           TEXT NOT NULL CHECK (origem IN ('MANUAL', 'FOTO')),
    comprovante_id   UUID UNIQUE REFERENCES comprovante(id),
    criado_por       UUID NOT NULL,
    criado_em        TIMESTAMPTZ NOT NULL DEFAULT now(),
    atualizado_em    TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- pagador, dono e autor precisam ser da mesma família da despesa
    FOREIGN KEY (pagador_id, familia_id) REFERENCES pessoa(id, familia_id),
    FOREIGN KEY (dono_id,    familia_id) REFERENCES pessoa(id, familia_id),
    FOREIGN KEY (criado_por, familia_id) REFERENCES pessoa(id, familia_id),

    -- coerência entre tipo, dono e divisão
    CONSTRAINT ck_tipo_coerente CHECK (
        (tipo = 'PESSOAL' AND dono_id IS NOT NULL AND dividir = FALSE AND modo_divisao IS NULL)
     OR (tipo = 'CASA' AND dono_id IS NULL AND dividir = TRUE  AND modo_divisao IS NOT NULL)
     OR (tipo = 'CASA' AND dono_id IS NULL AND dividir = FALSE AND modo_divisao IS NULL)
    ),
    -- despesa vinda de foto precisa apontar para o comprovante
    CONSTRAINT ck_origem_foto CHECK (origem = 'MANUAL' OR comprovante_id IS NOT NULL)
);

CREATE INDEX ix_despesa_mes       ON despesa (familia_id, data_compra);
CREATE INDEX ix_despesa_duplicada ON despesa (familia_id, valor_centavos, data_compra);

CREATE TABLE parcela (
    despesa_id      UUID NOT NULL REFERENCES despesa(id) ON DELETE CASCADE,
    pessoa_id       UUID NOT NULL REFERENCES pessoa(id),
    percentual      NUMERIC(5,2) NOT NULL CHECK (percentual > 0 AND percentual <= 100),
    valor_centavos  BIGINT NOT NULL CHECK (valor_centavos >= 0),
    PRIMARY KEY (despesa_id, pessoa_id)
);

-- ---------- Integridade das parcelas (conferida no COMMIT) ----------
-- Despesa dividida: parcelas somam exatamente o valor e os percentuais somam 100.
-- Despesa não dividida: nenhuma parcela.

CREATE FUNCTION fn_confere_parcelas() RETURNS TRIGGER AS $$
DECLARE
    v_id       UUID;
    v_desp     despesa%ROWTYPE;
    v_soma     BIGINT;
    v_pct      NUMERIC;
    v_qtd      INT;
BEGIN
    -- NEW/OLD têm campos diferentes em cada tabela: decidir antes de ler
    IF TG_TABLE_NAME = 'despesa' THEN
        v_id := NEW.id;
    ELSIF TG_OP = 'DELETE' THEN
        v_id := OLD.despesa_id;
    ELSE
        v_id := NEW.despesa_id;
    END IF;

    SELECT * INTO v_desp FROM despesa WHERE id = v_id;
    IF NOT FOUND THEN
        RETURN NULL;  -- despesa excluída: parcelas saem junto (CASCADE)
    END IF;

    SELECT COALESCE(SUM(valor_centavos), 0), COALESCE(SUM(percentual), 0), COUNT(*)
      INTO v_soma, v_pct, v_qtd
      FROM parcela WHERE despesa_id = v_id;

    IF v_desp.dividir THEN
        IF v_qtd < 2 OR v_soma <> v_desp.valor_centavos OR v_pct <> 100 THEN
            RAISE EXCEPTION 'Parcelas da despesa % inválidas: % parcelas, soma % de %, % por cento',
                v_id, v_qtd, v_soma, v_desp.valor_centavos, v_pct;
        END IF;
    ELSIF v_qtd > 0 THEN
        RAISE EXCEPTION 'Despesa % não é dividida e não pode ter parcelas', v_id;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER tg_parcela_confere
    AFTER INSERT OR UPDATE OR DELETE ON parcela
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_confere_parcelas();

CREATE CONSTRAINT TRIGGER tg_despesa_confere
    AFTER INSERT OR UPDATE ON despesa
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION fn_confere_parcelas();

-- ---------- Supabase: fechar a API pública ----------
-- O Supabase expõe o schema public pela API REST com a chave anon.
-- RLS ligado e nenhuma policy = ninguém acessa por lá; só o backend
-- Spring (conexão direta como dono das tabelas) lê e grava.

ALTER TABLE familia                   ENABLE ROW LEVEL SECURITY;
ALTER TABLE pessoa                    ENABLE ROW LEVEL SECURITY;
ALTER TABLE categoria                 ENABLE ROW LEVEL SECURITY;
ALTER TABLE categoria_palavra         ENABLE ROW LEVEL SECURITY;
ALTER TABLE estabelecimento_categoria ENABLE ROW LEVEL SECURITY;
ALTER TABLE comprovante               ENABLE ROW LEVEL SECURITY;
ALTER TABLE despesa                   ENABLE ROW LEVEL SECURITY;
ALTER TABLE parcela                   ENABLE ROW LEVEL SECURITY;

-- A tabela de controle do Flyway também fica no schema public: fechar do mesmo jeito.
DO $$
BEGIN
    IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN
        EXECUTE 'ALTER TABLE public.flyway_schema_history ENABLE ROW LEVEL SECURITY';
    END IF;
END $$;
