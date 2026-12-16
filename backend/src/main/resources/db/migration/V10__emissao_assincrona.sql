-- Emissão assíncrona dos títulos (Cenário 1, Figuras 8 e 9 do M2).
--   payments.refunded_at / failure_reason: compensação quando a emissão falha (UC 4.2 FA4).
--   tickets.operator_ref: identificador do título devolvido pelo operador (UC 4.4, passo "O operador devolve o identificador").

ALTER TABLE payments ADD COLUMN refunded_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE payments ADD COLUMN failure_reason VARCHAR(255);

ALTER TABLE tickets ADD COLUMN operator_ref VARCHAR(60);
