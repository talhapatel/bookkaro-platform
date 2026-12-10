# Running BookKaro locally — fast, and without port errors

## TL;DR

```bash
cd bookkaro-platform
./run.sh            # everything → app http://localhost:3000 · Grafana :3001 · Kafka UI :8090 · AI via Groq
./run.sh --ollama   # optional: AI on your computer (Ollama inside Docker, capped at 4 CPUs) instead of Groq
./run.sh --clean    # first stop old BookKaro containers and anything blocking our ports
```

Only two Compose files exist: `docker-compose.yml` (everything) and `compose.ollama.yml` (the optional local model, added by `--ollama`).
The AI assistant uses **Groq's free cloud API** by default: put `GROQ_API_KEY=gsk_...` in `.env` (free key, no card:
https://console.groq.com/keys). Without a key it still works, in basic mode (rules instead of AI).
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
| `./run.sh` | **~10–25 min** — ≈3 GB images (incl. Grafana) + Maven/npm deps + 6 service images | **~1–2 min** | ~2–4 min (rebuilds changed services) |
| `./run.sh --ollama` | + ~3–8 min (Ollama ≈1 GB + qwen2.5:1.5b ≈1 GB) — runs **in the background**, the app is usable before | + ~10 s | same |

Where the first-run time goes:

| Step | Why it's slow the first time |
|---|---|
| Pull base images (maven, node, postgres+pgvector, kafka, redis, nginx, JRE) | ~1.5 GB from Docker Hub |
| `mvn package` inside Docker | downloads ~300 MB of dependencies (Spring Boot, Spring AI, Hibernate…) into a **cache mount**, reused next time |
| `npm ci` | ~300 MB of node modules, cached in an image layer |
| Services start | each service creates its tables with Flyway in its own database; catalog seeds ~240 shows, booking builds ~30 000 seats from the Kafka events (~30-60 s) |
| Memory | 6 JVMs (≤ 512 MB each) + Kafka + Postgres + Grafana: give Docker **8 GB** (12 GB with `--ollama`) |

## The AI: Groq by default, Ollama if you want it local

| | `./run.sh` (default) | `./run.sh --ollama` |
|---|---|---|
| Where the model runs | Groq's cloud (free tier, rate limited) | on your computer, in Docker |
| Speed | ⚡ 1-3 s per answer | 10-60 s (Docker has no GPU on a Mac) |
| Load on your laptop | none | high (capped: 4 CPUs, 6 GB) |
| Needs | `GROQ_API_KEY` in `.env` | nothing; downloads `qwen2.5:1.5b` (~1 GB) the first time |
| Works offline | no | yes |

- Groq speaks the **OpenAI API**, so Spring AI uses its OpenAI client with Groq's base URL - no code change. The same
  setting runs on the public server (key in OpenBao, [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md)).
- Another Groq model: `GROQ_MODEL=...` in `.env` (and `GROQ_MODELS=a,b` for the chat's model picker).
- The chat text and tool results (show times, demo bookings) go to Groq. Fine for demo data; think twice with real data.
- Ollama slow? Pick `qwen2.5:0.5b` in the chat header, or lower the cap in `.env`: `OLLAMA_CPUS=2`, `OLLAMA_NUM_THREADS=2`.
  Better answers, more CPU: `OLLAMA_CHAT_MODEL=qwen2.5:3b`.

Tips to make it faster:
- Use Groq (the default) unless you need the AI offline.
- Give Docker enough memory: **8 GB**, **12 GB** with `--ollama` (Docker Desktop → Settings → Resources).
- Don't `docker system prune -a` routinely — it deletes the caches that make the next start fast.

---

## Why you got `Bind for 127.0.0.1:5432 failed: port is already allocated`

A port can be used by **one** program at a time. Something on your Mac was already using **5432**
(the Postgres port). Most likely one of:

1. **The old BookKaro project** (the separate `hungrycoders-bookkaro` repo, `compose.yaml` → container `hungrycoders-bookkaro-postgres-1`) — it also publishes 5432.
2. A Postgres installed on your Mac (Homebrew, Postgres.app).
3. Another project's Docker container.

**Fixed now:** `docker-compose.yml` publishes Postgres, Redis and Kafka on **unusual** ports (15432, 16379, 19094),
only on 127.0.0.1, so they can't clash with a local install. The app itself is on 3000, and that is configurable:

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
| a service keeps restarting / `exited (137)` | out of memory | raise Docker memory to 8–12 GB |
| page loads but "Cannot reach BookKaro" / 502 from the gateway | a service is still starting | wait for `./run.sh` to finish; `./run.sh status`; `./run.sh logs <service>` |
| seat map empty right after the first start | booking-service is still reading `ShowScheduled` events | wait ~30 s and reload |
| assistant says "basic mode" | no `GROQ_API_KEY` in `.env` (or, with `--ollama`, the model is still downloading) | add the key and `./run.sh`; with Ollama wait for `./run.sh logs ollama-init` |
| Docker CPU at 800-1000 %, app "cannot be reached" | Ollama is answering on the CPU | `./run.sh stop && ./run.sh` (Groq), or pick `qwen2.5:0.5b` in the chat |
| old data / weird state | volumes from earlier runs | `./run.sh reset && ./run.sh` |
| Ctrl+C prints "Gracefully stopping…" | you ran `docker compose up` in the foreground | use `./run.sh` (background) and `./run.sh stop` |

## Running services from IntelliJ instead

Open the `backend` folder as a Maven project. Start only the infrastructure in Docker:

```bash
docker compose up -d postgres db-init redis kafka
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
