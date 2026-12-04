-- Data e hora de partida da viagem escolhida na pesquisa.
-- Permite à Ana marcar várias viagens (outro dia, ou o regresso Viana do Castelo -> Braga no mesmo dia).
-- Fica vazia nas reservas criadas antes (ex.: a reserva #1 dos dados de demonstração).

ALTER TABLE reservations ADD COLUMN departure_at TIMESTAMP WITH TIME ZONE;
