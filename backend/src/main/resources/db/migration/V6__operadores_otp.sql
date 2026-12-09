-- Operadores que o motor de rotas (OTP2) devolve e que ainda não existiam na tabela operators.
-- Sem eles, a reserva de um percurso com estes autocarros era recusada ("Operador desconhecido").
-- Os códigos são os mesmos que o frontend usa (routeService.js) e que as tarifas simuladas conhecem.

INSERT INTO operators (code, name, transport) VALUES
    ('TUBA_BCL', 'TUBA – Transportes Urbanos de Barcelos', 'AUTOCARRO'),
    ('AVE',      'Ave Mobilidade',                         'AUTOCARRO'),
    ('CAV_L1',   'Mov Cávado – Lote 1',                    'AUTOCARRO'),
    ('CAV_L2',   'Mov Cávado – Lote 2',                    'AUTOCARRO'),
    ('MOBIAVE',  'MobiAve (Famalicão)',                    'AUTOCARRO')
ON CONFLICT (code) DO NOTHING;
