# Pipeline Camel do PentaMove

Serviço à parte do backend (o "Worker Pool" do diagrama de deployment do M2), em **Pipes and Filters**:
os *filters* são rotas Apache Camel e os *pipes* são tópicos Apache Kafka. Tem três partes:

1. **Ingestão GTFS** (Figura 12 do M2): recebe os feeds dos operadores, valida-os, corrige-os e entrega-os
   ao motor de rotas (OTP2 do `Motor_Rotas_OTP2`).
2. **Recolha de GPS**: lê as posições do simulador de GPS e publica-as no Kafka.
3. **Envio de emails** (Cenário 1): avisa o passageiro por email quando os bilhetes são emitidos
   ou quando a compra é anulada.

## Ingestão GTFS

    pasta de entrada (MAP simulado)
      -> importacao-gtfs   -> map.gtfs.raw        (claim check: só a referência ao ZIP guardado em data/gtfs-raw)
      -> extracao-gtfs     -> map.gtfs.extracted  (lotes de até 500 registos do mesmo ficheiro + FEED_END)
      -> validacao-gtfs    -> map.gtfs.valid      (linhas más saem para map.gtfs.rejected, uma mensagem cada)
      -> normalizacao-gtfs -> map.gtfs.normalized (formatos corrigidos e contados)
      -> publicacao-gtfs   -> ZIP em OTP_DATA_DIR + manifesto-gtfs.json + build-config.json, estado em gtfs_feeds
    erros: map.gtfs.rejected -> registo-erros-gtfs -> gtfs_rejections

| Componente (fichas) | Rota | Lê de | Escreve em |
|---|---|---|---|
| Importação GTFS do MAP | `ImportacaoRoute` | pasta `data/inbox` | map.gtfs.raw |
| Extração de Dados | `ExtracaoRoute` + `Extractor` | map.gtfs.raw | map.gtfs.extracted |
| Validação de Dados | `ValidacaoRoute` + `Validator` | map.gtfs.extracted | map.gtfs.valid / map.gtfs.rejected |
| Normalização de Dados | `NormalizacaoRoute` + `Normalizer` | map.gtfs.valid | map.gtfs.normalized |
| Publicação no Motor de Rotas | `PublicacaoRoute` + `FeedPublisher` | map.gtfs.normalized | ZIP para o OTP2, gtfs_feeds |
| Registo de Erros GTFS | `RegistoErrosRoute` | map.gtfs.rejected | gtfs_rejections |

O nome do ZIP recebido é `FONTE-AAAA-MM-DD.zip`, em que FONTE é o feedId do motor de rotas
(`TUB_BRAGA`, `GUIMABUS`, `CP`, `AVE`, `TUBA_BCL`, `CAV_L1`, `CAV_L2`, `MOBIAVE`). Ex.: `CP-2026-12-09.zip`.
O feed publicado fica com o nome que o motor já usa para essa fonte (lido do `manifesto-gtfs.json` ou do
`build-config.json`), ou `gtfs_FONTE.zip` se for uma fonte nova (e é acrescentada ao `build-config.json`).

**Validação** (cada registo sozinho): campos obrigatórios, horas válidas (até 47:59:59), datas, inteiros,
fusos horários, `route_type`, paragens dentro de Portugal continental. Aceita formatos que têm conserto.

**Normalização** (o que antes se corrigia à mão nos ZIPs): `6:50:00` → `06:50:00`, `7:05` → `07:05:00`,
`41,55` → `41.55`, `timepoint` `1.0` → `1`, `2026-12-09` → `20261209`, `#1a7f4b` → `1A7F4B`, cabeçalhos com
espaços/maiúsculas/BOM, `routes.agency_id` vazio num feed com um só operador. Cada correção é contada.

**Publicação** (só no FEED_END): confirma que chegaram todos os registos (senão FEED_INCOMPLETO), retira os
registos órfãos (viagem sem linha ou calendário, horário sem viagem ou paragem: REFERENCIA_INEXISTENTE),
e se mais de **5 %** dos registos ficaram de fora recusa o feed (MAIS_DE_5_POR_CENTO_INVALIDOS). Se estiver
tudo bem, monta o ZIP (ficheiros validados + `shapes.txt`, `feed_info.txt`, `fare_*.txt`, ... intactos) e troca-o
de uma vez (move atómico). **Um feed recusado nunca substitui o anterior.** Feed igual ao ativo (sha256) é
ignorado; feed mais antigo do que o ativo é FEED_DESATUALIZADO; feed a meio há 30 min é FEED_INCOMPLETO.
Erros técnicos (disco, base de dados) têm 3 novas tentativas (1 s, 5 s, 25 s) e depois ERRO_TECNICO.

Testado com os 8 feeds do motor de rotas: todos **ACTIVE**, 0 registos retirados. No da AVE a Normalização
fez ~83 000 correções (1 114 horas `6:50:00` e o `timepoint` `1.0` em todos os horários).

Depois de publicar, o motor de rotas só usa o feed novo quando o grafo for reconstruído
(`Motor_Rotas_OTP2`: `docker compose --profile build run --rm otp-build`, precisa de ~10 GB de RAM).

| Variável | Para que serve | Por omissão |
|---|---|---|
| `GTFS_PIPELINE` | `on` ou `off` (off: só a recolha de GPS, sem base de dados) | `on` |
| `GTFS_INBOX` | pasta de entrada dos feeds | `data/inbox` |
| `GTFS_RAW` | cópia de cada ZIP recebido | `data/gtfs-raw` |
| `GTFS_STAGING` | ficheiros de cada feed enquanto chega | `data/staging` |
| `OTP_DATA_DIR` | onde o feed é publicado. Para atualizar o motor do grupo: `../Motor_Rotas_OTP2/data` | `data/otp` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | PostgreSQL (tabelas da migração V7 do backend) | `localhost:5432/pentamove`, `pentamove` |

Resultados: http://localhost:8080/api/gtfs/feeds e http://localhost:8080/api/gtfs/rejections.
Feeds de exemplo para a demonstração: ver `samples/LEIA-ME.md`.

## Réplicas, partições e rastreio (M3, ponto 6)

- **Partições:** ao arrancar, o pipeline cria os tópicos com `KAFKA_PARTITIONS` partições (3 por omissão) e aumenta
  os que já existiam com menos (`KafkaTopics`). A chave das mensagens é o `feedId`: os lotes de um feed ficam todos
  na mesma partição, por ordem, e feeds diferentes repartem-se pelas partições.
- **Réplicas:** cada rota tem o seu `groupId`. Uma segunda instância com
  `PIPELINE_ROUTES=validacao-gtfs,normalizacao-gtfs` junta-se aos mesmos grupos e o Kafka divide as partições entre
  as réplicas. No Windows (PowerShell), noutro terminal:

      $env:PIPELINE_ROUTES="validacao-gtfs,normalizacao-gtfs"; $env:INSTANCE_ID="replica-2"; $env:GPS_SIMULATION_MODE="off"; .\mvnw.cmd compile exec:java

  Em Docker: serviço `pipeline-filtros` (2 réplicas; `--scale pipeline-filtros=3` para mais).
- **Rastreio:** a Importação dá a cada feed um `traceId` (o `messageId` da mensagem raw), copiado para todos os lotes,
  o FEED_END e os erros. Cada rota escreve uma linha por mensagem com a instância e o traceId:

      [replica-2] validacao-gtfs trace=3f6b2c1e feed=AVE-2026-12-09 lote 12 stop_times.txt: 500 linhas, 0 inválidas

  Para seguir um feed: procurar `trace=3f6b2c1e` nos logs de todas as instâncias.
- **Recombinação:** a Publicação lê de `PUBLICACAO_INPUT` (por omissão `map.gtfs.normalized`). Para inserir um filter
  antes dela, o filter novo lê `map.gtfs.normalized`, escreve noutro tópico e muda-se só esta variável.

 (simulador do motor de rotas)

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

## Envio de emails (Cenário 1)

As notificações ao passageiro (passo 9 do Cenário 1, UC 4.8) são enviadas por email, em vez das notificações
push previstas no M2. O mecanismo é o mesmo: o backend só publica um evento no Kafka (através da tabela outbox)
e o email é enviado aqui, de forma assíncrona. Assim, um servidor de email lento ou em baixo nunca atrasa
o pagamento nem a emissão dos bilhetes (RNF_A1).

| Rota | Lê de | O que envia |
|---|---|---|
| `envio-email-bilhetes` | `pentamove.bilhetes.emitidos` | Email com os bilhetes; o QR code de cada um vai em anexo (PNG) |
| `envio-email-compra-anulada` | `pentamove.compras.anuladas` | Email a avisar que a emissão falhou, a compra foi anulada e o valor devolvido |

Os dois tópicos são escritos pelo backend (ver `docs/API.md`, secção "Pagamentos e bilhetes"). Os consumidores
usam grupos fixos (`pentamove-envio-email`, `pentamove-envio-email-anulacoes`) com `autoOffsetReset=latest`:
na primeira vez que o pipeline arranca não reenvia emails de compras antigas; depois disso, o Kafka guarda a
posição e os eventos publicados com o pipeline parado são enviados quando ele voltar.

O envio está **desligado por omissão**. Para o ligar:

| Variável | Para que serve | Exemplo |
|---|---|---|
| `TICKETS_EMAIL_ENABLED` | `true` liga as duas rotas de email | `false` |
| `SMTP_HOST` / `SMTP_PORT` | servidor de email (STARTTLS) | `smtp.gmail.com` / `587` |
| `SMTP_USERNAME` / `SMTP_PASSWORD` | conta que envia | no Gmail, uma **palavra-passe de aplicação** (Conta Google → Segurança), não a palavra-passe normal |
| `SMTP_FROM` | remetente | a mesma conta |
| `TICKETS_DEMO_EMAIL` | destinatário de todos os emails (demonstração: os passageiros não têm email real) | o vosso email |

Com o docker-compose, estas variáveis vêm do ficheiro `.env` da raiz (ver `.env.example`). Nunca pôr valores
reais no `.env.example` nem no Git. Se `TICKETS_EMAIL_ENABLED=true` e faltar alguma variável, o pipeline não arranca
e diz qual falta.

No PC (PowerShell), só com o envio de emails:

    $env:GTFS_PIPELINE="off"; $env:GPS_SIMULATION_MODE="off"; $env:TICKETS_EMAIL_ENABLED="true"
    $env:SMTP_HOST="smtp.gmail.com"; $env:SMTP_USERNAME="..."; $env:SMTP_PASSWORD="..."
    $env:SMTP_FROM="..."; $env:TICKETS_DEMO_EMAIL="..."
    .\mvnw.cmd compile exec:java

Arrancar o pipeline **antes** de fazer a compra. No log aparece `Evento de bilhetes recebido do Kafka.` e depois
`Email de bilhetes enviado com sucesso.`

## Correr no PC

1. Na raiz do repositório: `docker compose up -d` (PostgreSQL + Kafka) e o backend a correr (cria as tabelas, V7).
   Para ver as mensagens: `docker compose --profile tools up -d` → http://localhost:8085.
2. Simulador ligado (para a recolha de GPS): em `Motor_Rotas_OTP2`, `docker compose up -d gps-simulator` (porta 18081).
3. Nesta pasta: `.\mvnw.cmd compile exec:java` (Windows) ou `./mvnw compile exec:java`.
4. Copiar um feed de `samples/` para `data/inbox/`.

Só a recolha de GPS, sem base de dados: `$env:GTFS_PIPELINE="off"` antes do passo 3.

Demonstração (PowerShell), a começar às 8h30 e 10× mais rápida:

    $env:GPS_SIMULATION_MODE="demo"; $env:GPS_SIMULATION_START="2026-12-09T08:30:00"; .\mvnw.cmd compile exec:java

De 5 em 5 s aparece no log, por exemplo: `recolha-gps 2026-12-09T08:31:17 (DEMO): 439 posições, 72 fora da região, 0 rejeitadas`.

Se o simulador estiver desligado, o pipeline avisa uma vez e continua a tentar (não pára).

Em contentor: `docker compose --profile app up -d --build` na raiz (usa `host.docker.internal:18081`; a pasta de entrada é `pipeline/data/inbox`).

Testes: `.\mvnw.cmd test` (CSV, Validação, Normalização, Extração, Publicação com os feeds de `samples/`, e recolha de GPS).
