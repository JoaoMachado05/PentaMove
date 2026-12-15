-- Operadores que o motor de rotas (OTP2) devolve e que ainda não existiam na tabela operators.
-- Sem eles, a reserva de um percurso com estes autocarros era recusada ("Operador desconhecido").
-- Os códigos são os mesmos que o frontend usa (routeService.js) e que as tarifas simuladas conhecem.

INSERT INTO operators (code, name, transport)
SELECT 'TUBA_BCL', 'TUBA – Transportes Urbanos de Barcelos', 'AUTOCARRO'
WHERE NOT EXISTS (
    SELECT 1 FROM operators WHERE code = 'TUBA_BCL'
);

INSERT INTO operators (code, name, transport)
SELECT 'AVE', 'Ave Mobilidade', 'AUTOCARRO'
WHERE NOT EXISTS (
    SELECT 1 FROM operators WHERE code = 'AVE'
);

INSERT INTO operators (code, name, transport)
SELECT 'CAV_L1', 'Mov Cávado – Lote 1', 'AUTOCARRO'
WHERE NOT EXISTS (
    SELECT 1 FROM operators WHERE code = 'CAV_L1'
);

INSERT INTO operators (code, name, transport)
SELECT 'CAV_L2', 'Mov Cávado – Lote 2', 'AUTOCARRO'
WHERE NOT EXISTS (
    SELECT 1 FROM operators WHERE code = 'CAV_L2'
);

INSERT INTO operators (code, name, transport)
SELECT 'MOBIAVE', 'MobiAve (Famalicão)', 'AUTOCARRO'
WHERE NOT EXISTS (
    SELECT 1 FROM operators WHERE code = 'MOBIAVE'
);
