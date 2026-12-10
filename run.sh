#!/usr/bin/env bash
# =====================================================================================
#  BookKaro - one command runs everything on your laptop (Docker Compose).
#
#   ./run.sh              the whole system: gateway, frontend, 6 services, Postgres, Redis, Kafka, Grafana, Kafka UI
#                         AI assistant: Groq's FREE cloud API - put GROQ_API_KEY=gsk_... in .env (https://console.groq.com/keys)
#   ./run.sh --ollama     same, but the AI runs on YOUR computer (Ollama in Docker, small model, capped at 4 CPUs)
#   ./run.sh --clean ...  first remove old BookKaro containers + anything blocking our ports
#
#   ./run.sh stop         stop everything (data is kept)
#   ./run.sh reset        stop + DELETE all BookKaro data (fresh demo data next start)
#   ./run.sh logs [svc]   follow logs (all services, or e.g. ./run.sh logs booking-service)
#   ./run.sh status       show containers
#
#  Two compose files only:  docker-compose.yml (everything)  +  compose.ollama.yml (optional local AI).
#  The public server runs on Kubernetes instead: docs/PRODUCTION_DEPLOY.md
# =====================================================================================
set -euo pipefail
cd "$(dirname "$0")"

# Ports: command line (UI_PORT=3005 ./run.sh) wins over .env, .env wins over the defaults.
CLI_UI="${UI_PORT:-}"; CLI_GRAFANA="${GRAFANA_PORT:-}"
# shellcheck source=/dev/null
if [ -f .env ]; then set -a; . ./.env; set +a; fi
UI_PORT="${CLI_UI:-${UI_PORT:-3000}}"
GRAFANA_PORT="${CLI_GRAFANA:-${GRAFANA_PORT:-3001}}"
export UI_PORT GRAFANA_PORT
SERVICES=(identity-service catalog-service booking-service payment-service notification-service assistant-service)

FILES=(-f docker-compose.yml)
ALL_FILES=(-f docker-compose.yml -f compose.ollama.yml)
CLEAN=false; WITH_OLLAMA=false
bold() { printf '\033[1m%s\033[0m\n' "$*"; }
ok()   { printf '\033[32m✔\033[0m %s\n' "$*"; }
warn() { printf '\033[33m!\033[0m %s\n' "$*"; }
die()  { printf '\033[31m✘ %s\033[0m\n' "$*"; exit 1; }

case "${1:-}" in
  stop)   docker compose "${ALL_FILES[@]}" stop; ok "Stopped (data kept). Start again: ./run.sh"; exit 0 ;;
  reset)  docker compose "${ALL_FILES[@]}" down -v --remove-orphans; ok "Everything removed incl. data."; exit 0 ;;
  logs)   shift; docker compose "${ALL_FILES[@]}" logs -f "${@:-${SERVICES[@]}}"; exit 0 ;;
  status) docker compose "${ALL_FILES[@]}" ps; exit 0 ;;
esac
for arg in "$@"; do
  case "$arg" in
    --ollama) WITH_OLLAMA=true ;;
    --clean) CLEAN=true ;;
    -h|--help) sed -n '2,17p' "$0"; exit 0 ;;
    *) die "Unknown option $arg (try --help)" ;;
  esac
done
if $WITH_OLLAMA; then
  FILES+=(-f compose.ollama.yml)
  AI_SHOWN="Ollama on this computer (${OLLAMA_CHAT_MODEL:-qwen2.5:1.5b})"
else
  # Started without --ollama after a run with it: stop the model so it doesn't keep using CPU and memory.
  docker compose "${ALL_FILES[@]}" rm -sf ollama ollama-init >/dev/null 2>&1 || true
  if [ -n "${GROQ_API_KEY:-}" ]; then
    export AI_CHAT_PROVIDER=openai AI_EMBEDDING_PROVIDER=none   # Groq speaks the OpenAI API; no embeddings there
    AI_SHOWN="Groq (${GROQ_MODEL:-openai/gpt-oss-20b}), free tier"
  else
    export AI_CHAT_PROVIDER=none
    AI_SHOWN="off - add GROQ_API_KEY to .env (free: https://console.groq.com/keys) or use ./run.sh --ollama"
    warn "No GROQ_API_KEY in .env: the assistant runs in basic mode. Free key, no card: https://console.groq.com/keys"
  fi
fi

bold "BookKaro - starting (AI: ${AI_SHOWN})"

# ---------------------------------------------------------------- 1. Docker running?
docker info >/dev/null 2>&1 || die "Docker is not running. Start Docker Desktop and try again."
docker compose version >/dev/null 2>&1 || die "Docker Compose v2 is missing (update Docker Desktop)."
MEM_GB=$(( $(docker info --format '{{.MemTotal}}') / 1024 / 1024 / 1024 ))
NEED=8; $WITH_OLLAMA && NEED=12   # 6 JVMs x ~0.5 GB + Kafka + Postgres + Grafana (+ the local model)
if [ "$MEM_GB" -lt "$NEED" ]; then
  warn "Docker has ${MEM_GB} GB RAM; ${NEED} GB recommended (Docker Desktop -> Settings -> Resources)."
else
  ok "Docker is running (${MEM_GB} GB RAM)"
fi

# ---------------------------------------------------------------- 2. clean old containers
if $CLEAN; then
  bold "Cleaning old BookKaro containers"
  docker compose "${ALL_FILES[@]}" down --remove-orphans >/dev/null 2>&1 || true
fi

# ---------------------------------------------------------------- 3. ports free?
PORTS=("$UI_PORT" "$GRAFANA_PORT" 8090 8081 8082 8083 8084 8085 8086 15432 16379 19094)
port_busy() { (echo >/dev/tcp/127.0.0.1/"$1") >/dev/null 2>&1; }
for port in "${PORTS[@]}"; do
  port_busy "$port" || continue
  # Is it one of OUR containers (already running)? Then compose will simply reuse it.
  ours=$(docker ps --filter "publish=$port" --filter "label=com.docker.compose.project=bookkaro" --format '{{.Names}}')
  [ -n "$ours" ] && continue
  other=$(docker ps --filter "publish=$port" --format '{{.Names}}' | head -1)
  if [ -n "$other" ]; then
    if $CLEAN; then
      warn "Port $port is used by container '$other' - stopping it (--clean)"
      docker stop "$other" >/dev/null
    else
      die "Port $port is used by another container: '$other'.
   Fix: ./run.sh --clean   (stops it)   or:  docker stop $other
   or use another port:  UI_PORT=3005 ./run.sh"
    fi
  else
    who=$(command -v lsof >/dev/null && lsof -nP -iTCP:"$port" -sTCP:LISTEN 2>/dev/null | awk 'NR==2{print $1" (pid "$2")"}')
    die "Port $port is used by a program on your computer: ${who:-unknown}.
   Fix: stop that program, or pick another port:  UI_PORT=3005 ./run.sh"
  fi
done
ok "Ports free: ${PORTS[*]}"

# ---------------------------------------------------------------- 4. build + start
START=$(date +%s)
FIRST_RUN=false; docker image inspect bookkaro-booking-service:local >/dev/null 2>&1 || FIRST_RUN=true
if $FIRST_RUN; then
  warn "First run: downloading images and building 6 services (typically 8-20 min, depends on your internet). Next runs: ~1-2 min."
fi
docker compose "${FILES[@]}" up -d --build --remove-orphans

# ---------------------------------------------------------------- 5. wait until every service is healthy
# Asked THROUGH the gateway, like the browser will: catalog, booking and the assistant answer = the system is ready.
printf 'Waiting for the 6 services (Flyway migrations + demo data)'
healthy() { curl -fs "http://localhost:${UI_PORT}/api/v1/cities" >/dev/null 2>&1 \
  && curl -fs "http://localhost:${UI_PORT}/api/v1/offers" >/dev/null 2>&1 \
  && curl -fs "http://localhost:${UI_PORT}/api/v1/assistant/status" >/dev/null 2>&1; }
for _ in $(seq 1 180); do
  healthy && break
  for svc in "${SERVICES[@]}"; do
    if [ "$(docker inspect -f '{{.State.Status}}' "bookkaro-${svc}-1" 2>/dev/null)" = "exited" ]; then
      echo; docker compose "${FILES[@]}" logs --tail 40 "$svc"; die "$svc stopped - see the log above."
    fi
  done
  printf '.'; sleep 2
done
echo
healthy || die "Services not healthy after 6 min. Check: ./run.sh status  and  ./run.sh logs"

ELAPSED=$(( $(date +%s) - START ))
ok "BookKaro is up in $((ELAPSED / 60))m $((ELAPSED % 60))s"
cat <<MSG

  🎬 Web app ......... http://localhost:${UI_PORT}
  🚪 API gateway ..... http://localhost:${UI_PORT}/api/v1/...   (routes to the 6 services)
  📘 Swagger UI ...... http://localhost:${UI_PORT}/swagger/booking/swagger-ui.html   (identity|catalog|booking|payment|notification|assistant)
  📈 Grafana ......... http://localhost:${GRAFANA_PORT}   (traces, metrics, logs)
  📨 Kafka UI ........ http://localhost:8090
  ✨ AI ............... ${AI_SHOWN}
$( if $WITH_OLLAMA; then echo "     the model downloads in the background: ./run.sh logs ollama-init"; fi )
  👤 demo@bookkaro.dev / Demo@1234      🔑 admin@bookkaro.dev / Admin@1234

  Logs: ./run.sh logs [booking-service]    Stop: ./run.sh stop    Fresh start: ./run.sh reset && ./run.sh
MSG
