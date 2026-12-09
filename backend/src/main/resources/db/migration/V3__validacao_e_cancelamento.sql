-- Validação dos bilhetes (Cenário 2) e cancelamento de viagens (compensação do Cenário 1).
-- tickets.used_at           -> quando o validador leu o título (estado UTILIZADO)
-- reservations.cancelled_at -> quando a viagem foi cancelada (estado CANCELADA, bilhetes ANULADO)

ALTER TABLE tickets ADD COLUMN used_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE reservations ADD COLUMN cancelled_at TIMESTAMP WITH TIME ZONE;
