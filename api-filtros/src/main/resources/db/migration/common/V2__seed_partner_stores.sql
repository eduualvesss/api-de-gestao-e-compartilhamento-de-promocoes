-- =============================================================================
-- V2__seed_partner_stores.sql
-- Carga inicial idempotente dos 9 varejistas suportados pela API de Busca
-- =============================================================================

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'SHOPEE', 'Shopee Brasil', TRUE, 10.00, 82.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'SHOPEE');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'ALIEXPRESS', 'AliExpress', TRUE, 8.00, 78.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'ALIEXPRESS');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'MERCADO_LIVRE', 'Mercado Livre', TRUE, 5.00, 88.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'MERCADO_LIVRE');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'AMAZON', 'Amazon Brasil', TRUE, 1.00, 92.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'AMAZON');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'MAGALU', 'Magazine Luiza', TRUE, 5.00, 88.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'MAGALU');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'KABUM', 'KaBuM!', TRUE, 5.00, 90.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'KABUM');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'CASAS_BAHIA', 'Casas Bahia', TRUE, 5.00, 84.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'CASAS_BAHIA');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'AMERICANAS', 'Americanas', TRUE, 5.00, 80.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'AMERICANAS');

INSERT INTO loja_parceira (id_loja, nome_exibicao, ativa, rate_limit_tps, confianca_base)
SELECT 'NETSHOES', 'Netshoes', TRUE, 5.00, 86.00
WHERE NOT EXISTS (SELECT 1 FROM loja_parceira WHERE id_loja = 'NETSHOES');
