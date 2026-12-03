-- Dados de demonstração: os operadores do Pentágono Urbano e a reserva do Cenário 1
-- (a Ana compra uma viagem Braga -> Viana do Castelo: troço TUB + troço CP, 4,85 €).

INSERT INTO operators (code, name, transport) VALUES
    ('TUB',      'Transportes Urbanos de Braga', 'AUTOCARRO'),
    ('GUIMABUS', 'Guimabus',                     'AUTOCARRO'),
    ('TRANSDEV', 'Transdev',                     'AUTOCARRO'),
    ('CP',       'CP – Comboios de Portugal',    'COMBOIO');

INSERT INTO passengers (name, email, phone)
VALUES ('Ana', 'ana@pentamove.pt', '912345678');

INSERT INTO reservations (passenger_id, origin, destination, currency, status)
SELECT id, 'Braga', 'Viana do Castelo', 'EUR', 'PENDENTE'
FROM passengers WHERE email = 'ana@pentamove.pt';

INSERT INTO reservation_segments (reservation_id, seq, operator_code, origin, destination, price, name, description)
SELECT r.id, 1, 'TUB', 'Braga', 'Braga', 1.75, 'Autocarro TUB', 'Primeiro percurso'
FROM reservations r JOIN passengers p ON p.id = r.passenger_id
WHERE p.email = 'ana@pentamove.pt';

INSERT INTO reservation_segments (reservation_id, seq, operator_code, origin, destination, price, name, description)
SELECT r.id, 2, 'CP', 'Braga', 'Viana do Castelo', 3.10, 'Comboio CP', 'Segundo percurso'
FROM reservations r JOIN passengers p ON p.id = r.passenger_id
WHERE p.email = 'ana@pentamove.pt';
