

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
| `/` | `HomePage.jsx` – pesquisa de viagens | por fazer |
| `/pagamento` | `CheckoutPage.jsx` – pagamento | feito |
| `/bilhetes` | `TicketsPage.jsx` – bilhetes e viagens | por fazer |
| `/perfil` | `ProfilePage.jsx` – conta e perfil | por fazer |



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

