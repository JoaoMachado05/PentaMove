# Feeds GTFS de exemplo (MAP simulado)

Para "receber" um feed, copia o ZIP para a pasta de entrada do pipeline (`pipeline/data/inbox`).
O nome tem de ser `FONTE-AAAA-MM-DD.zip`, em que FONTE é o feedId do motor de rotas
(TUB_BRAGA, GUIMABUS, CP, AVE, TUBA_BCL, CAV_L1, CAV_L2, MOBIAVE) ou DEMO para estes exemplos.

| Ficheiro | O que mostra | Resultado esperado |
|---|---|---|
| `DEMO-2026-12-05.zip` | Feed pequeno de Braga com defeitos que têm conserto: horas `6:50:00` e `7:08`, `timepoint` `1.0`, data `2026-12-01`, cor `#1a7f4b`, routes.txt sem `agency_id` | **ACTIVE**, com as correções contadas (HORA_NORMALIZADA, INTEIRO_NORMALIZADO, DATA_NORMALIZADA, COR_NORMALIZADA, AGENCIA_PREENCHIDA); `gtfs_DEMO.zip` publicado |
| `DEMO-2026-12-05.zip` outra vez | Mesmo feed repetido (Desafio 4) | Não é processado: sha256 igual ao feed ativo |
| `DEMO-2026-12-01.zip` | Feed mais antigo do que o ativo (Desafio 4) | **STALE**, erro FEED_DESATUALIZADO; o ativo não muda |
| `DEMO-2026-12-06.zip` | Paragem em Madrid, paragem sem id, paragem sem nome, hora 25:61, frequência 0, horário numa paragem e numa viagem que não existem | Erros COORDENADAS_FORA_DA_REGIAO, CAMPO_OBRIGATORIO_EM_FALTA, HORA_INVALIDA, FORMATO_INVALIDO, REFERENCIA_INEXISTENTE; mais de 5 % → **REJECTED** (MAIS_DE_5_POR_CENTO_INVALIDOS) e o feed de 12-05 continua publicado |
| `feed-sem-nome.zip` | Nome fora do formato | Erro NOME_DE_FEED_INVALIDO |

**Com um feed real:** copia, por exemplo, `Motor_Rotas_OTP2/data/gtfs_ave_2026_AGENCIA_CORRIGIDA_OTP2.zip`
para a pasta de entrada com o nome `AVE-2026-12-09.zip`. Resultado: **ACTIVE**, 92 374 registos, ~83 000 correções
(1 114 horas `6:50:00` → `06:50:00` e `timepoint` `1.0` → `1`).

Resultados: http://localhost:8080/api/gtfs/feeds e http://localhost:8080/api/gtfs/rejections
Mensagens nos tópicos: Kafka UI em http://localhost:8085 (`docker compose --profile tools up -d`).
