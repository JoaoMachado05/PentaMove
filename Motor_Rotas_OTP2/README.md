# Motor de Rotas e Simulador de Posição dos Autocarros

## 1. Pré-requisitos

- Git LFS
- Docker Desktop

## 2. Atualização do repositório e configuração do Git LFS

Na raiz do repositório, abre o PowerShell e verifica se existem alterações locais pendentes:

```powershell
git status
```

Se existirem alterações pendentes, faz commit na branch atual antes de mudar de branch.

Muda para a branch `main` e confirma que estás na branch correta (o resultado do segundo comando deve ser `main`):

```powershell
git switch main
git branch --show-current
```

Atualiza a `main` e configura o Git LFS:

```powershell
git pull --ff-only origin main
git lfs install
git lfs pull
git lfs ls-files
```

Os GTFS já estão no repositório. O `git lfs pull` descarrega o grafo (`graph.obj`) e o mapa (`noroeste-portugal.osm.pbf`). Não é necessário reconstruir o grafo nem configurar git lfs track.

## 3. Arrancar o motor de rotas

Abre o Docker Desktop e executa, a partir da raiz do repositório:

```powershell
cd Motor_Rotas_OTP2
docker compose -f docker-compose.yml -f docker-compose.interface.yml up -d --build
```

Verifica se os três serviços (`otp`, `interface` e `gps-simulator`) estão em execução:

```powershell
docker compose -f docker-compose.yml -f docker-compose.interface.yml ps
```

O OTP2 pode demorar algum tempo a carregar o grafo.

## 4. Endereços

| Serviço | Endereço |
| --- | --- |
| Interface Testes OTP2 | http://localhost:18300 |
| Página de testes | http://localhost:18300/testes-pentagono.html |
| OpenTripPlanner 2 | http://localhost:18080 |
| GraphiQL | http://localhost:18080/graphiql |
| Simulador GPS | http://localhost:18081 |
| Estado da API GPS | http://localhost:18081/api/health |

## 5. Desligar os serviços

Na pasta `Motor_Rotas_OTP2`:

```powershell
docker compose -f docker-compose.yml -f docker-compose.interface.yml down
```

Para voltar a arrancar, utiliza o comando do passo 3. Se a interface abrir mas o planeamento falhar, verifica os logs do OTP2:

```powershell
docker compose logs -f otp
```

Se o grafo estiver em falta, executa novamente `git lfs pull` na raiz do repositório.
