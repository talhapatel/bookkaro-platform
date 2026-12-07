# Running BookKaro locally — fast, and without port errors

## TL;DR

```bash
cd bookkaro-platform
./run.sh            # gateway + 6 services + frontend + Postgres + Redis + Kafka → http://localhost:3000
./run.sh --ai-groq  # + AI via Groq's FREE cloud API (fast, no load on your laptop)  ← recommended
./run.sh --ai-native # + AI via the Ollama app on your Mac (uses the GPU)
./run.sh --ai       # + AI via Ollama inside Docker (CPU only: slowest, capped at 4 CPUs)
./run.sh --obs      # + Grafana (traces, metrics)            → http://localhost:3001
./run.sh --full     # everything
./run.sh --clean    # first stop old BookKaro containers and anything blocking our ports
```

`./run.sh` checks Docker and your ports **before** starting, runs everything in the background (`-d`),
waits until the gateway can reach catalog, booking and the assistant, then prints the URLs and how long it took.

| Command | What it does |
|---|---|
| `./run.sh logs` | follow the logs of all six services (`./run.sh logs booking-service` for one) |
| `./run.sh status` | list the containers |
| `./run.sh stop` | stop everything, **keep** data |
| `./run.sh reset` | stop and **delete** all BookKaro data (fresh demo data next time) |

(Windows: run it from Git Bash or WSL.)

---

## How long does it take? (yes — the first time is the slow one)

The first run downloads Docker images and all Maven/npm dependencies, then compiles everything.
After that, Docker **caches** all of it.

| Mode | First run (downloads) | Next runs, no code change | After changing code |
|---|---|---|---|
| `./run.sh` (lean) | **~8–20 min** — ≈1.5 GB images + Maven/npm deps + 6 service images | **~1–2 min** | ~2–4 min (rebuilds changed services) |
| `./run.sh --obs` | + ~2–5 min (Grafana LGTM image ≈1.5 GB) | + ~10 s | same |
| `./run.sh --ai` | + ~3–8 min (Ollama ≈1 GB + qwen2.5:1.5b ≈1 GB) — runs **in the background**, the app is usable before | + ~10 s | same |

Where the first-run time goes:

| Step | Why it's slow the first time |
|---|---|
| Pull base images (maven, node, postgres+pgvector, kafka, redis, nginx, JRE) | ~1.5 GB from Docker Hub |
| `mvn package` inside Docker | downloads ~300 MB of dependencies (Spring Boot, Spring AI, Hibernate…) into a **cache mount**, reused next time |
| `npm ci` | ~300 MB of node modules, cached in an image layer |
| Services start | each service creates its tables with Flyway in its own database; catalog seeds ~240 shows, booking builds ~30 000 seats from the Kafka events (~30-60 s) |
| Memory | 6 JVMs (≤ 512 MB each) + Kafka + Postgres: give Docker **6 GB** (10 GB with `--ai`) |

## Choosing how to run the AI (all free)

Docker Desktop on a Mac or Windows laptop **cannot use the GPU**, so `./run.sh --ai` runs the model on your CPU.
A 3B model then uses every core for 10-60 s per answer — that is the 1000 % CPU you see in Docker Desktop, and it can
make the whole app feel unreachable. Pick the option that fits your machine:

| Option | Cost | Speed | Load on your laptop | Setup |
|---|---|---|---|---|
| **`./run.sh --ai-groq`** (recommended) | free tier, no card | ⚡ 1-3 s | none | free key at https://console.groq.com/keys → `GROQ_API_KEY=gsk_...` in `.env` |
| `./run.sh --ai-gemini` | free tier | fast | none | key at https://aistudio.google.com/apikey → `GEMINI_API_KEY=...` in `.env` |
| `./run.sh --ai-native` | free | 3-10 s (Apple GPU) | medium | install the Ollama app (https://ollama.com/download), `ollama pull qwen2.5:3b` |
| `./run.sh --ai` | free | 10-60 s | **high** (capped: 4 CPUs, 6 GB) | nothing; downloads `qwen2.5:1.5b` (~1 GB) |

Notes:
- **Free tiers are rate limited** (requests per minute / per day, see the provider's console). Plenty for learning;
  the app's own limit is 12 chat messages per user per minute.
- With the cloud options the AI provider sees the chat text and the tool results (show times, your bookings in the
  demo). Fine for this demo data; think about it before using real customer data.
- Groq and Gemini speak the **OpenAI API**, so Spring AI uses the same OpenAI client with a different
  `spring.ai.openai.base-url` — no code change. That is the power of Spring AI's `ChatModel` abstraction.
- Models on Groq change over time; pick another with `GROQ_MODEL=...` (and `GROQ_MODELS=a,b` for the chat's picker).
  Same for `GEMINI_MODEL`.
- Still on Docker Ollama and it's slow? In the chat header pick `qwen2.5:0.5b`, or lower the cap in `.env`:
  `OLLAMA_CPUS=2`, `OLLAMA_NUM_THREADS=2`. Embeddings are off by default (keyword RAG); `AI_EMBEDDING_PROVIDER=ollama` turns them on.

Tips to make it faster:
- Use `./run.sh` (lean) unless you're working on AI or observability.
- For AI use `./run.sh --ai-groq` (free, nothing to download) or `./run.sh --ai-native` — see the table above.
- Give Docker enough memory: **6 GB** lean, **10 GB** with local AI (Docker Desktop → Settings → Resources).
- Don't `docker system prune -a` routinely — it deletes the caches that make the next start fast.

---

## Why you got `Bind for 127.0.0.1:5432 failed: port is already allocated`

A port can be used by **one** program at a time. Something on your Mac was already using **5432**
(the Postgres port). Most likely one of:

1. **The old BookKaro project** (the separate `hungrycoders-bookkaro` repo, `compose.yaml` → container `hungrycoders-bookkaro-postgres-1`) — it also publishes 5432.
2. A Postgres installed on your Mac (Homebrew, Postgres.app).
3. Another project's Docker container.

**Fixed now:** the new `docker-compose.yml` no longer publishes Postgres, Redis or Kafka to your Mac at all.
They talk only on Docker's internal network, so they can't clash with anything. Only the **gateway** (3000:
the app AND the API) is published, and it is configurable:

```bash
UI_PORT=3005 ./run.sh      # or put UI_PORT in .env
```

## Port-error toolbox

```bash
# 1. Who is using port 5432 (or 3000...)?
lsof -nP -iTCP:5432 -sTCP:LISTEN          # a program on your Mac
docker ps --filter publish=5432           # a Docker container

# 2a. It's a container -> stop it
docker stop <container-name>

# 2b. It is the OLD BookKaro project (hungrycoders-bookkaro repo) -> stop that whole project
cd .. && docker compose down              # run in the folder that has the old compose.yaml

# 2c. It's Postgres installed with Homebrew
brew services stop postgresql@16          # (or quit Postgres.app)

# 3. Start clean: remove old BookKaro containers + orphans, keep data
./run.sh --clean
```

## Full clean-up (when things are really messed up)

```bash
./run.sh reset                    # BookKaro containers + BookKaro volumes (database, kafka)
docker ps -a                      # anything else still around?
docker stop $(docker ps -q)       # stop ALL running containers (every project!)
docker container prune -f         # delete stopped containers
docker builder prune -f           # free build cache (next build is slower again)
```

## Other common problems

| Symptom | Cause | Fix |
|---|---|---|
| `Docker is not running` | Docker Desktop closed | open Docker Desktop, wait for the whale icon to be steady |
| a service keeps restarting / `exited (137)` | out of memory | raise Docker memory to 6–10 GB |
| page loads but "Cannot reach BookKaro" / 502 from the gateway | a service is still starting | wait for `./run.sh` to finish; `./run.sh status`; `./run.sh logs <service>` |
| seat map empty right after the first start | booking-service is still reading `ShowScheduled` events | wait ~30 s and reload |
| assistant says "basic mode" | no AI model configured / still downloading | `./run.sh --ai-groq`, or `./run.sh --ai` and wait for `ollama-init` to finish |
| Docker CPU at 800-1000 %, app "cannot be reached" | the model is answering on the CPU | `./run.sh stop && ./run.sh --ai-groq` (or `--ai-native`); see "Choosing how to run the AI" |
| old data / weird state | volumes from earlier runs | `./run.sh reset && ./run.sh` |
| Ctrl+C prints "Gracefully stopping…" | you ran `docker compose up` in the foreground | use `./run.sh` (background) and `./run.sh stop` |

## Running services from IntelliJ instead

Open the `backend` folder as a Maven project. Start only the infrastructure in Docker:

```bash
docker compose -f docker-compose.yml -f compose.dev-ports.yml up -d postgres db-init redis kafka
```

Then run each service you need (`IdentityServiceApplication`, `CatalogServiceApplication`, ...) with these
environment variables (unusual ports on purpose - no clashes):

```
DB_PORT=15432;REDIS_PORT=16379;KAFKA_BOOTSTRAP=localhost:19094
```

Each service listens on its own port (identity 8081 … assistant 8086) and finds the others on `localhost:<port>`
(the defaults in `bookkaro-common.yml`). Frontend: `cd frontend && npm install && VITE_DIRECT=true npm run dev`
→ http://localhost:5173 (Vite routes each `/api/v1/...` prefix to the right port, like the gateway).

Changed the code of one service while everything runs in Docker? Rebuild just that one:
`docker compose up -d --build booking-service` (the others keep running).
