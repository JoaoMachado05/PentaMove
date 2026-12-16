

\# PentaMove



Plataforma de compra de viagens e emissão de títulos de transporte.



\## Tecnologias



\- Java 21

\- Spring Boot

\- Maven Wrapper



\## Pré-requisitos



\- Git

\- JDK 21

\- Docker Desktop (para a base de dados e o Kafka)

\- Ligação à Internet na primeira execução



\## Instalação



Clonar o repositório:



```bash

git clone URL\_DO\_REPOSITORIO

cd PentaMove

```



\## Base de dados e Kafka (Docker)



É preciso ter o Docker Desktop instalado e aberto. Na raiz do repositório:



```bash

docker compose up -d

```



Isto arranca o PostgreSQL (porta 5432) e o Kafka (porta 9092). Depois é só correr o backend
como em baixo: o Flyway cria as tabelas e os dados de demonstração na primeira execução.



\- Ver tópicos e mensagens do Kafka: `docker compose --profile tools up -d` e abrir http://localhost:8085

\- Apagar a base de dados e começar do zero: `docker compose down -v`

\- Mudar portas ou palavras-passe: copiar `.env.example` para `.env`



Alterações ao esquema da base de dados: criar um ficheiro novo em
`backend/src/main/resources/db/migration` (V3\_\_descricao.sql, V4\_\_...). Nunca alterar uma migração que já esteja na `main`.



Os endpoints da API estão descritos em `docs/API.md`.



\## Executar o backend



Windows PowerShell:



```powershell

cd backend

.\\mvnw.cmd spring-boot:run

```



Linux / macOS:



```bash

cd backend

chmod +x mvnw

./mvnw spring-boot:run

```



## Correr tudo em containers

Em vez de correr o backend com `mvnw`, pode-se levantar tudo no Docker (PostgreSQL, Kafka, Kafka UI,
backend e pipeline Camel), na raiz do repositório:

```powershell
docker compose --profile app --profile tools up -d --build
```

- `--build` volta a compilar o backend e o pipeline com o código atual. **Sem ele, os containers continuam com a
  versão antiga** depois de um `git pull`. Os dados (base de dados e Kafka) ficam guardados.
- Não correr ao mesmo tempo o backend com `mvnw`: os dois usam a porta 8080.
- O frontend corre fora do Docker: `cd frontend`, `npm install` (só da primeira vez) e `npm run dev`
  → http://localhost:5173.
- A pesquisa de viagens precisa do motor de rotas, que tem o seu próprio compose (ver `Motor_Rotas_OTP2/README.md`).

## Cenário 1 – compra de uma viagem (demonstração)

A Ana compra uma viagem Braga → Viana do Castelo com um troço TUB e um troço CP, num só pagamento.
O pedido e a confirmação do pagamento são HTTP (respondem logo); a emissão dos bilhetes, a compensação e as
notificações são assíncronas, por mensagens Kafka:

```
POST /confirm ─▶ pentamove.pagamentos.confirmados ─▶ geração de títulos (pede o título a cada operador, 3 tentativas)
                    ├─ ok    ─▶ pentamove.bilhetes.emitidos ─▶ Camel: email com os QR codes
                    └─ falha ─▶ pentamove.emissao.falhada   ─▶ compensação: reserva anulada e valor devolvido
                                                               ─▶ pentamove.compras.anuladas ─▶ Camel: email a avisar
```

Para demonstrar:

1. No frontend: pesquisar a viagem, reservar, pagar com MB WAY e carregar em "Simular confirmação do pagamento".
   Os bilhetes aparecem sozinhos ao fim de alguns segundos (e em "Os meus bilhetes").
2. No Kafka UI (http://localhost:8085 → Topics): as mensagens em `pentamove.pagamentos.confirmados` e
   `pentamove.bilhetes.emitidos`.
3. Falha de um operador (exceção do passo 7): pôr a CP a "não responder" e fazer outra compra com a CP.
   A compra é anulada, o valor devolvido e aparecem mensagens em `pentamove.emissao.falhada` e `pentamove.compras.anuladas`.

   ```powershell
   Invoke-RestMethod -Method Post   http://localhost:8080/api/demo/operators/CP/failure   # CP em falha
   Invoke-RestMethod -Method Delete http://localhost:8080/api/demo/operators/CP/failure   # CP volta ao normal
   ```

O que é simulado (sistemas externos, como previsto no M2): o gateway de pagamento, os sistemas de bilhética dos
operadores e a devolução do dinheiro. O Kafka, a base de dados e o envio de emails são reais.

- Endpoints e formato das mensagens: `docs/API.md`.
- Emails (variáveis `TICKETS_EMAIL_ENABLED`, `SMTP_*`, `TICKETS_DEMO_EMAIL`): `pipeline/README.md`.

\## Desenvolvimento



\- Não enviar ficheiros de compilação da pasta `target/`.

\- Não colocar palavras-passe ou tokens no repositório.

\- Criar uma branch para cada funcionalidade.

\- Usar commits pequenos e descritivos.


\## Frontend: páginas e rotas



As rotas estão em `frontend/src/App.jsx`. Todas as páginas usam o mesmo layout
(`src/layouts/AppLayout.jsx`), que já mostra o Header e o rodapé.



| Endereço | Página | Estado |
|---|---|---|
| `/` | `HomePage.jsx` – pesquisa de viagens | feito |
| `/linhas` | `LinesPage.jsx` – linhas e veículos no mapa | feito |
| `/pagamento` | `CheckoutPage.jsx` – pagamento | feito |
| `/bilhetes` | `TicketsPage.jsx` – bilhetes e viagens | feito |
| (popup no Header) | `ProfilePage.jsx` – conta e perfil | feito |



Para fazer uma página: trabalhar só no ficheiro dela em `src/pages/` (e nos componentes
e estilos que criar). Não incluir o `<Header />` na página, porque o layout já o mostra.
Para criar uma página nova, acrescentar uma linha `<Route ... />` no `App.jsx`.



\## Aplicação no telemóvel (PWA)



O site pode ser instalado no telemóvel como uma aplicação e abre mesmo sem rede
(os bilhetes já vistos continuam disponíveis). Isto só funciona na versão de produção:



```bash

cd frontend

npm run build

npm run preview -- --host

```



No telemóvel (ligado à mesma rede Wi-Fi), abrir o endereço "Network" que aparece no terminal
e escolher "Adicionar ao ecrã principal". Ficheiros: `public/manifest.webmanifest`,
`public/sw.js` e os ícones em `public/icons/`.

