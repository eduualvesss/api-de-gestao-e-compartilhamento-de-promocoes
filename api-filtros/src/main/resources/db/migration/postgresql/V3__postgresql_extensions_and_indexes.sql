-- =============================================================================
-- V3__postgresql_extensions_and_indexes.sql
-- Recursos exclusivos do PostgreSQL 16+: pg_trgm, indices parciais e GIN
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX IF NOT EXISTS idx_oferta_ean_gtin
    ON oferta_externa (ean_gtin)
    WHERE ean_gtin IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_oferta_status_score
    ON oferta_externa (status_filtro, score_qualidade DESC, coletado_em DESC)
    WHERE em_estoque = TRUE;

CREATE INDEX IF NOT EXISTS idx_oferta_fila_publicacao
    ON oferta_externa (status_publicacao, score_qualidade DESC, expira_em ASC)
    WHERE status_filtro = 'APPROVED' AND em_estoque = TRUE;

CREATE INDEX IF NOT EXISTS idx_oferta_titulo_trgm
    ON oferta_externa USING gin (titulo gin_trgm_ops);
