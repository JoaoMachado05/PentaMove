# API do PentaMove

Base: `http://localhost:8080/api`. Os erros vêm sempre como `{"message": "..."}`
(400 pedido inválido, 404 não encontrado, 409 estado não permite a operação).

Ao criar um endpoint novo, acrescentem-no aqui no mesmo pull request, para o frontend
e o backend trabalharem com o mesmo contrato.

## Reservas

| Método | Caminho | Descrição |
|---|---|---|
| POST | `/reservations` | Cria uma reserva nova (`PENDENTE`) com o percurso escolhido na página inicial (HTTP 201) |
| GET | `/reservations/{id}` | Reserva com os troços e o total |
| GET | `/reservations?passengerId={id}` | Reservas de um passageiro (mais recentes primeiro) |

Pedido `POST /reservations` (ex.: o regresso Viana do Castelo → Braga no mesmo dia):

```json
{
  "passengerId": 1,
  "origin": "Viana do Castelo",
  "destination": "Braga",
  "departureAt": "2026-12-05T18:05:00Z",
  "legs": [
    { "operator": "CP", "origin": "Viana do Castelo", "destination": "Braga (Estação)", "price": 3.10, "name": "Comboio CP", "description": "Regional" },
    { "operator": "TUB", "origin": "Braga (Estação)", "destination": "Braga", "price": 1.75, "name": "Autocarro TUB", "description": "Linha 7" }
  ]
}
```

Compras duplicadas: se a passageira já tiver uma viagem **paga** com a mesma origem e destino **no mesmo dia**
(a qualquer hora; o regresso, com origem e destino trocados, não conta),
a API responde **409** com `{"message": "...", "code": "VIAGEM_DUPLICADA"}`. A página pergunta
"Queres comprar outra?" e, se a resposta for sim, repete o pedido com `"allowDuplicate": true`.

A página inicial cria a reserva ao carregar em "Escolher" e abre o pagamento dessa reserva
(`/pagamento`, com o percurso e o `reservationId` no estado da navegação).

Resposta (GET e POST):

```json
{
  "id": 1,
  "origin": "Braga",
  "destination": "Viana do Castelo",
  "currency": "EUR",
  "total": 4.85,
  "status": "PENDENTE",
  "departureAt": null,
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
| POST | `/payments/{paymentId}/confirm` | Simula o gateway a confirmar → `PAGAMENTO_CONFIRMADO`; a reserva passa a `PAGA` e é publicada a mensagem `pentamove.pagamentos.confirmados` |
| GET | `/payments/{paymentId}/tickets` | Bilhetes do pagamento: lista vazia enquanto a emissão assíncrona não terminar |
| GET | `/payments/{paymentId}` | Estado do pagamento, com a parte de cada operador (`operatorShares`) |

A emissão dos bilhetes já não é pedida pelo frontend: depois da confirmação acontece por Kafka.

```
POST /confirm ─▶ pentamove.pagamentos.confirmados ─▶ geração de títulos (pede o título a cada operador, 3 tentativas)
                    ├─ ok    ─▶ pentamove.bilhetes.emitidos ─▶ Camel: email com os QR codes
                    └─ falha ─▶ pentamove.emissao.falhada   ─▶ compensação: reserva CANCELADA, pagamento PAGAMENTO_REEMBOLSADO
                                                               ─▶ pentamove.compras.anuladas ─▶ Camel: email a avisar
```

Os operadores são simulados. Para demonstrar a falha (exceção do passo 7 do Cenário 1):

| Método | Caminho | Descrição |
|---|---|---|
| POST | `/demo/operators/{code}/failure` | O operador passa a "não responder" (ex.: `CP`) |
| DELETE | `/demo/operators/{code}/failure` | O operador volta a funcionar |
| GET | `/demo/operators/failures` | Operadores em falha: `{"failing": ["CP"]}` |

Estados do pagamento: `PEDIDO_RECEBIDO` → `PAGAMENTO_CONFIRMADO` → (se a emissão falhar) `PAGAMENTO_REEMBOLSADO`.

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
| DELETE | `/tickets/history?passengerId={id}` | Limpar histórico: os bilhetes `UTILIZADO` e `ANULADO` deixam de aparecer na lista (ficam guardados na base de dados, coluna `hidden`). Devolve `{"removed": n}` |
| POST | `/tickets/{ticketId}/validate` | Simula o validador a bordo (Cenário 2): o bilhete passa a `UTILIZADO`. Se já estiver utilizado ou anulado → 409 com a mensagem do motivo |
| POST | `/reservations/{id}/cancel` | Cancela uma viagem paga: reserva `CANCELADA`, bilhetes `ANULADO`, valor devolvido (simulado). Se algum bilhete já foi utilizado → 409 |

Cada bilhete vem com os dados da reserva a que pertence, para a página os agrupar por viagem:

```json
{ "ticketId": "…", "reservationId": 1, "reservationOrigin": "Braga",
  "reservationDestination": "Viana do Castelo", "reservationStatus": "PAGA", "reservationTotal": 4.85,
  "seq": 2, "operator": "CP", "operatorName": "CP – Comboios de Portugal", "transport": "COMBOIO",
  "origin": "Braga", "destination": "Viana do Castelo", "amount": 3.10, "currency": "EUR",
  "qrCode": "PENTAMOVE|CP|…", "status": "VALIDO", "issuedAt": "2026-12-03T18:57:00Z", "usedAt": null }
```

Estados de um bilhete: `VALIDO` → `UTILIZADO` (validado) ou `VALIDO` → `ANULADO` (viagem cancelada).

Resposta de `POST /reservations/{id}/cancel`:

```json
{ "reservationId": 1, "reservationStatus": "CANCELADA", "refundedAmount": 4.85, "currency": "EUR", "tickets": [ … ] }
```

## Dados de demonstração

A migração `V2__dados_demonstracao.sql` cria os operadores (TUB, Guimabus, Transdev, CP),
a passageira Ana (id 1) e a reserva 1 (Braga → Viana do Castelo, TUB 1,75 € + CP 3,10 €).
Para voltar ao estado inicial: `docker compose down -v && docker compose up -d`.

## Pipeline GTFS (só leitura)

### Posições de veículos no mapa

`GET /api/vehicles?lineId=TUB_BRAGA%3A2` recebe o identificador completo da linha no OTP2.
O backend lê a última recolha completa publicada pelo Camel em `map.gps.snapshots`.
A recolha cobre a área geográfica definida pelo filtro GPS do pipeline. A página consulta
este endpoint a cada cinco segundos enquanto uma linha está selecionada.

| Estado | Significado |
|---|---|
| `AVAILABLE` | Há uma recolha recente para o operador. Uma lista vazia indica zero veículos observados nessa linha dentro da região. |
| `UNAVAILABLE` | Ainda não chegou uma recolha ou o operador não tem cobertura. |
| `STALE` | A última recolha ultrapassou três intervalos de recolha, com uma tolerância mínima de 30 segundos. |

`simulatedAt` indica a data e hora do relógio da simulação em Portugal continental.
`collectedAt` indica o instante real da recolha em UTC. Ambos podem ser nulos antes
da primeira recolha. O frontend usa `/api/graphql` do OTP2 para o catálogo, os horários
programados por data e a geometria de cada variante.

### Feeds e rejeições

Estado dos feeds recebidos pelo pipeline Camel e erros registados (tabelas escritas pelo serviço `pipeline`).

| Método | Caminho | O que devolve |
|---|---|---|
| GET | `/api/gtfs/feeds` | Feeds recebidos: `feedId`, `source`, `feedDate`, `status` (RECEIVING, ACTIVE, SUPERSEDED, REJECTED, STALE, INCOMPLETE), `records`, `invalidRecords`, `correctedRecords`, `publishedFile`, `message` |
| GET | `/api/gtfs/rejections?feedId=DEMO-2026-12-06` | Últimos 200 erros (opcionalmente de um feed): `failedAt`, `file`, `line`, `recordId`, `reasonCode`, `reason` |

## Assistente de viagem

Depois da compra, o site pergunta se a viagem é de passeio ou de trabalho. Em passeio, sugere sítios no destino
escolhidos pela IA (Google Gemini, modelo `gemini-3.5-flash-lite`, rápido, com `gemini-3.8-flash` de reserva; plano gratuito) **só** a partir da tabela `places` (lista verificada, V8).
Sem a variável `GEMINI_API_KEY` (e opcionalmente `GEMINI_MODEL`), ou se a IA falhar, devolve a lista base (`aiUsed: false`). A chave fica só no backend.

| Método | Caminho | O que faz |
|---|---|---|
| POST | `/api/assistant/trip-plan` | Corpo `{city, purpose: LAZER\|TRABALHO, language: pt\|en\|es\|fr, arrival: "10:27", date: "2026-12-10"}`. Devolve `{purpose, aiUsed, intro, places: [{id, name, category, description, tip, why, walkMinutes, visitMinutes, lat, lon}], returnSuggestion}` |
| GET | `/api/assistant/places?city=Viana do Castelo` | A lista verificada de sítios da cidade |
| GET | `/api/assistant/status` | `{aiEnabled, provider, model}` |
