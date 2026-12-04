-- "Limpar histórico" na página dos bilhetes: o passageiro deixa de ver os bilhetes usados e anulados.
-- Os registos não se apagam (repartição de receitas por operador e auditoria); ficam só escondidos.

ALTER TABLE tickets ADD COLUMN hidden BOOLEAN NOT NULL DEFAULT FALSE;
