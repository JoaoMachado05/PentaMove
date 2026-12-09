# Pipeline Camel do PentaMove

Serviço à parte do backend (o "Worker Pool" do diagrama de deployment do M2), em **Pipes and Filters**:
os *filters* são rotas Apache Camel e os *pipes* são tópicos Apache Kafka.

## Recolha de GPS (simulador do motor de rotas)

A rota `recolha-gps` (`RecolhaGpsRoute`) vai buscar de X em X tempo as posições ao simulador de GPS do
`Motor_Rotas_OTP2` (`GET /api/vehicles?at=...`), valida cada veículo e publica no Kafka:

    timer -> recolha-gps -> map.gps.positions   (chave = vehicleId, uma mensagem por veículo)
                         -> map.gps.rejected    (dados avariados: sem coordenadas, sem id)

Veículos fora do Norte de Portugal (o GTFS da CP traz o país inteiro) são descartados e só contados
no log (padrão *Message Filter*): não são erros, só não interessam ao Pentágono Urbano.

| Variável | Para que serve | Por omissão |
|---|---|---|
| `GPS_SIMULATOR_URL` | endereço do simulador | `http://localhost:18081` |
| `GPS_SIMULATION_MODE` | `live` (hora atual), `demo` (demonstração) ou `off` (desligado) | `live` |
| `GPS_SIMULATION_INTERVAL_MS` | frequência de recolha das posições | `5000` |
| `GPS_SIMULATION_START` | data e hora inicial da demonstração (`AAAA-MM-DDTHH:MM:SS`) | hoje às 08:30 |
| `GPS_SIMULATION_SPEED` | velocidade do relógio na demonstração (10 = 10× mais rápido) | `10` |
| `KAFKA_BROKERS` | Kafka | `localhost:9092` |

Cada mensagem de `map.gps.positions` tem: `vehicleId`, `operator`, `operatorName`, `vehicleType` (bus/train),
`line`, `routeKey`, `tripId`, `headsign`, `lat`, `lon`, `bearing`, `speedKmh`, `simulatedAt`, `collectedAt`,
`simulation: true` e `schemaVersion`. As posições são estimadas a partir dos horários GTFS: **não são GPS real**.

## Correr no PC

1. Na raiz do repositório: `docker compose up -d` (Kafka). Para ver as mensagens:
   `docker compose --profile tools up -d` → http://localhost:8085.
2. Simulador ligado: em `Motor_Rotas_OTP2`, `docker compose up -d gps-simulator` (porta 18081).
3. Nesta pasta: `.\mvnw.cmd compile exec:java` (Windows) ou `./mvnw compile exec:java`.

Demonstração (PowerShell), a começar às 8h30 e 10× mais rápida:

    $env:GPS_SIMULATION_MODE="demo"; $env:GPS_SIMULATION_START="2026-12-09T08:30:00"; .\mvnw.cmd compile exec:java

De 5 em 5 s aparece no log, por exemplo: `recolha-gps 2026-12-09T08:31:17 (DEMO): 439 posições, 72 fora da região, 0 rejeitadas`.

Se o simulador estiver desligado, o pipeline avisa uma vez e continua a tentar (não pára).

Em contentor: `docker compose --profile app up -d --build` na raiz (usa `host.docker.internal:18081`).

Testes: `.\mvnw.cmd test` (variáveis, relógio simulado e validação das posições).
