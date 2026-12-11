# BookKaro 🎬

A movie-ticket booking app, like BookMyShow, built to learn and show full-stack engineering.

- **Backend:** Java 21, Spring Boot 4, 6 microservices, PostgreSQL (one database per service), Kafka, Redis
- **Frontend:** React 19, Vite, TanStack Query, Tailwind CSS
- **AI:** Spring AI chat assistant that can find shows and book seats (you confirm before money moves)
- **Deploy:** Docker Compose on your laptop; Kubernetes (k3s) + Argo CD on a free Oracle Cloud server

**Live demo:** https://bookkaro-talha.duckdns.org

| Browse | Seat selection | Ticket + AI assistant |
|---|---|---|
| ![home](docs/images/home.png) | ![seats](docs/images/seat-selection.png) | ![ticket](docs/images/ticket-and-assistant.png) |

## The whole system in one picture

```mermaid
flowchart TD
  U["Browser (React app)"] --> I["Ingress: Traefik<br/>HTTPS"]
  I --> G["API Gateway<br/>checks login, picks the service"]
  G --> ID["identity<br/>login"]
  G --> CA["catalog<br/>movies, shows"]
  G --> BO["booking<br/>seats"]
  G --> PA["payment<br/>pay, refund"]
  G --> NO["notification<br/>inbox"]
  G --> AS["assistant<br/>AI chat"]
  ID & CA & BO & PA & NO & AS --> DB[("PostgreSQL<br/>one database each")]
  CA & BO & PA --> K{{"Kafka<br/>events between services"}}
  K --> BO & PA & NO
```

On your laptop there is no Ingress: you open the gateway directly on http://localhost:3000.

## Run it on your laptop

You need **Docker Desktop** with 8 GB memory (Settings → Resources).

```bash
git clone https://github.com/talhapatel/bookkaro-platform.git
cd bookkaro-platform
cp .env.example .env          # settings; add a free Groq key here for the AI (see the file)
docker compose up -d --build  # first time 10-25 min, after that 1-2 min
```

Open http://localhost:3000

| Login | Email | Password |
|---|---|---|
| Customer | `demo@bookkaro.dev` | `Demo@1234` |
| Admin | `admin@bookkaro.dev` | `Admin@1234` |

Test payments: card `4111 1111 1111 1111` works, `4000 0000 0000 0002` is declined. UPI `success@bookkaro` works.
Coupons: `FIRST50`, `WEEKEND20`, `FLAT100`.

| Useful command | What it does |
|---|---|
| `docker compose ps` | which containers are running |
| `docker compose logs -f booking-service` | follow one service's log |
| `docker compose up -d --build booking-service` | rebuild one service after a code change |
| `docker compose down -v` | delete everything, including data (fresh start) |

Other local pages: Grafana http://localhost:3001 · Kafka UI http://localhost:8090 ·
Swagger http://localhost:3000/swagger/booking/swagger-ui.html

**Something wrong?**

| You see | Fix |
|---|---|
| `Cannot connect to the Docker daemon` | start Docker Desktop |
| `port is already allocated` | another app uses port 3000: stop it, or set `UI_PORT=3005` in `.env` |
| 502 / "Cannot reach BookKaro" | services still starting; wait a minute, check `docker compose ps` |
| container `exited (137)` | out of memory: give Docker more memory |
| AI says "AI is off" | add `AI_CHAT_PROVIDER=openai` and `GROQ_API_KEY` to `.env`, run `docker compose up -d` again |

## Folders

```
bookkaro-platform/
├── backend/
│   ├── common/        shared code: security, errors, outbox + Kafka
│   ├── contracts/     events and HTTP clients services use to talk to each other
│   └── services/      gateway, identity, catalog, booking, payment, notification, assistant
├── frontend/          React app
├── deploy/            Kubernetes, Argo CD and server scripts (see deploy/README.md)
├── .github/workflows/ CI/CD pipeline and uptime check
├── docker-compose.yml runs everything on your laptop
└── docs/              the guides below
```

Every service has the same folders: `controller/ service/ repository/ entity/ dto/ event/ config/`.

## Guides

| Read | What you learn |
|---|---|
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | the services, their data, how they talk (Kafka, saga), the main design patterns |
| [AI.md](docs/AI.md) | the AI assistant: prompts, tools, RAG, memory, MCP |
| [DEPLOY.md](docs/DEPLOY.md) | the Oracle server: Kubernetes, Argo CD, secrets, HTTPS, what to do when it's down |
| [CI_CD.md](docs/CI_CD.md) | from `git push` to the live site, and the tests |
| [INTERVIEW_GUIDE.md](docs/INTERVIEW_GUIDE.md) | how to explain this project, and a 10-minute live demo |
| [api.http](docs/api.http) | every API call, runnable from IntelliJ or VS Code |

## Run a service from IntelliJ

```bash
docker compose up -d postgres db-init redis kafka     # only the infrastructure
```

Open `backend/` as a Maven project and run e.g. `BookingServiceApplication` with these environment variables:
`DB_PORT=15432;REDIS_PORT=16379;KAFKA_BOOTSTRAP=localhost:19094` (services use ports 8081-8086).
Frontend: `cd frontend && npm install && VITE_DIRECT=true npm run dev` → http://localhost:5173

## Run tests

```bash
cd backend && ./mvnw test     # unit + architecture tests
cd backend && ./mvnw verify   # + integration tests with a real Postgres (needs Docker)
cd frontend && npm test
```
