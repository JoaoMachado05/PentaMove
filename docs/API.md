# API do PentaMove

Base: `http://localhost:8080/api`. Os erros vêm sempre como `{"message": "..."}`
(400 pedido inválido, 404 não encontrado, 409 estado não permite a operação).

Ao criar um endpoint novo, acrescentem-no aqui no mesmo pull request, para o frontend
e o backend trabalharem com o mesmo contrato.

## Reservas

| Método | Caminho | Descrição |
|---|---|---|
| GET | `/reservations/{id}` | Reserva com os troços e o total |
| GET | `/reservations?passengerId={id}` | Reservas de um passageiro (mais recentes primeiro) |

Resposta:

```json
{
  "id": 1,
  "origin": "Braga",
  "destination": "Viana do Castelo",
  "currency": "EUR",
  "total": 4.85,
  "status": "PENDENTE",
  "legs": [
    { "operator": "TUB", "origin": "Braga", "destination": "Braga", "price": 1.75, "name": "Autocarro TUB", "description": "Primeiro percurso" },
    { "operator": "CP", "origin": "Braga", "destination": "Viana do Castelo", "price": 3.10, "name": "Comboio CP", "description": "Segundo percurso" }
  ]
}
```

## Pagamentos e bilhetes (Cenário 1)

| Método | Caminho | Descrição |
|---|---|---|
| POST | `/payments` | Cria o pedido de pagamento → `PEDIDO_RECEBIDO` (HTTP 202) |
| POST | `/payments/{paymentId}/confirm` | Confirma → `PAGAMENTO_CONFIRMADO`; a reserva passa a `PAGA` |
| POST | `/payments/{paymentId}/tickets` | Emite um título por troço (repetir o pedido devolve os mesmos) |
| GET | `/payments/{paymentId}` | Estado do pagamento |

Pedido `POST /payments`:

```json
{ "reservationId": 1, "method": "MB_WAY", "phoneNumber": "912345678" }
```

Os troços e o valor vêm da reserva guardada na base de dados (o campo `segments` ainda é
aceite, mas é ignorado).

Título emitido:

```json
{ "ticketId": "…", "operator": "CP", "origin": "Braga", "destination": "Viana do Castelo",
  "amount": 3.10, "currency": "EUR", "qrCode": "PENTAMOVE|CP|…", "status": "VALIDO" }
```

## Bilhetes (página "Os meus bilhetes")

| Método | Caminho | Descrição |
|---|---|---|
| GET | `/tickets?passengerId={id}` | Bilhetes de um passageiro, os mais recentes primeiro |
| GET | `/tickets/{ticketId}` | Um bilhete |

Cada bilhete vem com os dados da reserva a que pertence, para a página os agrupar por viagem:

```json
{ "ticketId": "…", "reservationId": 1, "reservationOrigin": "Braga",
  "reservationDestination": "Viana do Castelo", "reservationStatus": "PAGA", "reservationTotal": 4.85,
  "seq": 2, "operator": "CP", "operatorName": "CP – Comboios de Portugal", "transport": "COMBOIO",
  "origin": "Braga", "destination": "Viana do Castelo", "amount": 3.10, "currency": "EUR",
  "qrCode": "PENTAMOVE|CP|…", "status": "VALIDO", "issuedAt": "2026-12-03T18:57:00Z" }
```

## Dados de demonstração

A migração `V2__dados_demonstracao.sql` cria os operadores (TUB, Guimabus, Transdev, CP),
a passageira Ana (id 1) e a reserva 1 (Braga → Viana do Castelo, TUB 1,75 € + CP 3,10 €).
Para voltar ao estado inicial: `docker compose down -v && docker compose up -d`.
