#!/usr/bin/env bash
# =====================================================================================
#  BookKaro - one-command local run of all microservices.
#
#   ./run.sh              gateway + 6 services + frontend + postgres + redis + kafka   (no AI, fastest)
#   ./run.sh --ai         + local LLM in Docker (Ollama on the CPU, small model, capped at 4 CPUs)
#   ./run.sh --ai-native  + Ollama app installed on your computer (Mac: uses the GPU, much faster)
#   ./run.sh --ai-groq    + Groq cloud API: FREE tier, very fast, nothing heavy on your laptop (GROQ_API_KEY in .env)
#   ./run.sh --ai-gemini  + Google Gemini API: FREE tier (GEMINI_API_KEY in .env)
#   ./run.sh --obs        + Grafana / traces / metrics (~1.5 GB first time)
#   ./run.sh --full       --ai + --obs
#   ./run.sh --clean ...  first remove old BookKaro containers + anything blocking our ports
#   ./run.sh --public     PUBLIC demo server: HTTPS URL via Caddy (DOMAIN in .env) or a Cloudflare tunnel (docs/DEPLOY_FREE.md)
#
#   ./run.sh stop         stop everything (data is kept)
#   ./run.sh reset        stop + DELETE all BookKaro data (fresh demo data next start)
#   ./run.sh logs [svc]   follow logs (all services, or e.g. ./run.sh logs booking-service)
#   ./run.sh status       show containers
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
ALL_FILES=(-f docker-compose.yml -f compose.ai.yml -f compose.ai-external.yml -f compose.observability.yml -f deploy/compose.public.yml)
ALL_PROFILES=(--profile tools --profile https --profile tunnel)
CLEAN=false; WITH_AI=false; WITH_OBS=false; AI_EXTERNAL=""; PUBLIC=false
bold() { printf '\033[1m%s\033[0m\n' "$*"; }
ok()   { printf '\033[32m✔\033[0m %s\n' "$*"; }
warn() { printf '\033[33m!\033[0m %s\n' "$*"; }
die()  { printf '\033[31m✘ %s\033[0m\n' "$*"; exit 1; }

case "${1:-}" in
  stop)   docker compose "${ALL_FILES[@]}" "${ALL_PROFILES[@]}" stop; ok "Stopped (data kept). Start again: ./run.sh"; exit 0 ;;
  reset)  docker compose "${ALL_FILES[@]}" "${ALL_PROFILES[@]}" down -v --remove-orphans; ok "Everything removed incl. data."; exit 0 ;;
  logs)   shift; docker compose "${ALL_FILES[@]}" logs -f "${@:-${SERVICES[@]}}"; exit 0 ;;
  status) docker compose "${ALL_FILES[@]}" ps; exit 0 ;;
esac
for arg in "$@"; do
  case "$arg" in
    --ai)    WITH_AI=true ;;
    --ai-native|--ai-groq|--ai-gemini) AI_EXTERNAL="${arg#--ai-}" ;;
    --obs)   WITH_OBS=true ;;
    --full)  WITH_AI=true; WITH_OBS=true ;;
    --clean) CLEAN=true ;;
    --public) PUBLIC=true ;;
    -h|--help) sed -n '2,18p' "$0"; exit 0 ;;
    *) die "Unknown option $arg (try --help)" ;;
  esac
done
$WITH_AI  && FILES+=(-f compose.ai.yml)

# ---------------------------------------------------------------- AI outside Docker (light on your laptop)
case "$AI_EXTERNAL" in
  native)
    export AI_CHAT_PROVIDER=ollama OLLAMA_BASE_URL=http://host.docker.internal:11434 AI_PROVIDER_LABEL="ollama (native)"
    export OLLAMA_CHAT_MODEL="${OLLAMA_CHAT_MODEL:-qwen2.5:3b}"
    curl -fs http://localhost:11434/api/tags >/dev/null 2>&1 || die "Ollama is not running on this computer.
   Install it from https://ollama.com/download (Mac: also 'brew install ollama'), start the Ollama app, then:
     ollama pull ${OLLAMA_CHAT_MODEL}
   and run ./run.sh --ai-native again."
    curl -fs http://localhost:11434/api/tags | grep -q "\"${OLLAMA_CHAT_MODEL}\"" \
      || warn "Model ${OLLAMA_CHAT_MODEL} is not downloaded yet. Run: ollama pull ${OLLAMA_CHAT_MODEL}"
    curl -fs http://localhost:11434/api/tags | grep -q '"qwen2.5:1.5b"' \
      || warn "Tip: also run 'ollama pull qwen2.5:1.5b' - used automatically when ${OLLAMA_CHAT_MODEL} needs more than 60 s"
    AI_SHOWN="$OLLAMA_CHAT_MODEL"; ok "Using Ollama on this computer (${OLLAMA_CHAT_MODEL})" ;;
  groq)
    [ -n "${GROQ_API_KEY:-}" ] || die "Add GROQ_API_KEY=gsk_... to .env (free key, no card: https://console.groq.com/keys)"
    export AI_CHAT_PROVIDER=openai AI_PROVIDER_LABEL=groq OPENAI_API_KEY="$GROQ_API_KEY"
    export OPENAI_BASE_URL=https://api.groq.com/openai/v1
    export OPENAI_CHAT_MODEL="${GROQ_MODEL:-openai/gpt-oss-20b}"
    export OPENAI_MODELS="${GROQ_MODELS:-openai/gpt-oss-20b,openai/gpt-oss-120b}"
    AI_SHOWN="$OPENAI_CHAT_MODEL"; ok "Using Groq (${OPENAI_CHAT_MODEL}) - free tier is rate limited per minute/day" ;;
  gemini)
    [ -n "${GEMINI_API_KEY:-}" ] || die "Add GEMINI_API_KEY=... to .env (free key: https://aistudio.google.com/apikey)"
    export AI_CHAT_PROVIDER=openai AI_PROVIDER_LABEL=gemini OPENAI_API_KEY="$GEMINI_API_KEY"
    export OPENAI_BASE_URL=https://generativelanguage.googleapis.com/v1beta/openai
    export OPENAI_CHAT_MODEL="${GEMINI_MODEL:-gemini-3.8-flash}"
    export OPENAI_MODELS="${GEMINI_MODELS:-$OPENAI_CHAT_MODEL}"
    AI_SHOWN="$OPENAI_CHAT_MODEL"; ok "Using Google Gemini (${OPENAI_CHAT_MODEL}) - free tier is rate limited" ;;
esac
if [ -n "$AI_EXTERNAL" ]; then
  $WITH_AI && die "Use either --ai (Ollama in Docker) or --ai-$AI_EXTERNAL, not both."
  export AI_EMBEDDING_PROVIDER="${AI_EMBEDDING_PROVIDER:-none}"
  [ "$AI_EMBEDDING_PROVIDER" = ollama ] && [ "$AI_EXTERNAL" != native ] && export AI_EMBEDDING_PROVIDER=none
  FILES+=(-f compose.ai-external.yml)
  docker compose -f docker-compose.yml -f compose.ai.yml rm -sf ollama ollama-init >/dev/null 2>&1 || true  # free the CPU
fi
$WITH_OBS && FILES+=(-f compose.observability.yml)

# ---------------------------------------------------------------- public demo server (docs/DEPLOY_FREE.md)
if $PUBLIC; then
  [ -n "${DEMO_ADMIN_PASSWORD:-}" ] || die "--public needs DEMO_ADMIN_PASSWORD in .env (deploy/oracle-setup.sh creates one)."
  [ "${JWT_SECRET:-}" ] || die "--public needs your own JWT_SECRET in .env (deploy/oracle-setup.sh creates one)."
  FILES+=(-f deploy/compose.public.yml)
  if [ -n "${DOMAIN:-}" ]; then
    export COMPOSE_PROFILES=https PUBLIC_URL="https://${DOMAIN}"
  else
    export COMPOSE_PROFILES=tunnel
  fi
fi

MODE="lean"; if $PUBLIC; then MODE="public"; fi; if $WITH_AI; then MODE="$MODE +AI (Docker)"; fi; if [ -n "$AI_EXTERNAL" ]; then MODE="$MODE +AI ($AI_EXTERNAL)"; fi; if $WITH_OBS; then MODE="$MODE +observability"; fi
bold "BookKaro - starting ($MODE)"

if ! $WITH_AI && [ -z "$AI_EXTERNAL" ] && [ "${AI_CHAT_PROVIDER:-none}" = "ollama" ]; then
  warn "Your .env sets AI_CHAT_PROVIDER=ollama but --ai was not given: the assistant will run in basic mode."
  warn "Use ./run.sh --ai / --ai-native / --ai-groq, or remove AI_CHAT_PROVIDER/AI_EMBEDDING_PROVIDER from .env."
fi

# ---------------------------------------------------------------- 1. Docker running?
docker info >/dev/null 2>&1 || die "Docker is not running. Start Docker Desktop and try again."
docker compose version >/dev/null 2>&1 || die "Docker Compose v2 is missing (update Docker Desktop)."
MEM_GB=$(( $(docker info --format '{{.MemTotal}}') / 1024 / 1024 / 1024 ))
NEED=6; $WITH_AI && NEED=10   # 6 JVMs x ~0.5 GB + Kafka + Postgres (+ the model)
if [ "$MEM_GB" -lt "$NEED" ]; then
  warn "Docker has ${MEM_GB} GB RAM; ${NEED} GB recommended (Docker Desktop -> Settings -> Resources)."
else
  ok "Docker is running (${MEM_GB} GB RAM)"
fi

# ---------------------------------------------------------------- 2. clean old containers
if $CLEAN; then
  bold "Cleaning old BookKaro containers"
  docker compose "${ALL_FILES[@]}" "${ALL_PROFILES[@]}" down --remove-orphans >/dev/null 2>&1 || true
fi

# ---------------------------------------------------------------- 3. ports free?
PORTS=("$UI_PORT"); $WITH_OBS && PORTS+=("$GRAFANA_PORT")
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

PUBLIC_LINK=""
if $PUBLIC && [ -n "${DOMAIN:-}" ]; then
  PUBLIC_LINK="https://${DOMAIN}   (the certificate can take a minute the first time)"
elif $PUBLIC; then
  for _ in $(seq 1 30); do
    PUBLIC_LINK=$(docker compose "${FILES[@]}" logs tunnel 2>/dev/null | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1)
    [ -n "$PUBLIC_LINK" ] && break; sleep 2
  done
  PUBLIC_LINK="${PUBLIC_LINK:-not ready yet - run: docker logs bookkaro-tunnel-1 2>&1 | grep trycloudflare}   (changes when the tunnel restarts)"
fi

ELAPSED=$(( $(date +%s) - START ))
ok "BookKaro is up in $((ELAPSED / 60))m $((ELAPSED % 60))s"
cat <<MSG

$( if $PUBLIC; then echo "  🌍 PUBLIC URL ...... ${PUBLIC_LINK}"; fi )
  🎬 Web app ......... http://localhost:${UI_PORT}
  🚪 API gateway ..... http://localhost:${UI_PORT}/api/v1/...   (routes to the 6 services)
  📘 Swagger UI ...... http://localhost:${UI_PORT}/swagger/booking/swagger-ui.html   (identity|catalog|booking|payment|notification|assistant)
$( if $WITH_OBS; then echo "  📈 Grafana ......... http://localhost:${GRAFANA_PORT}"; fi )
$( if $WITH_AI; then echo "  ✨ AI model downloads in the background: docker compose -f docker-compose.yml -f compose.ai.yml logs -f ollama-init"; fi )
$( if [ -n "$AI_EXTERNAL" ]; then echo "  ✨ AI: $AI_EXTERNAL (${AI_SHOWN:-})  status: http://localhost:${UI_PORT}/api/v1/assistant/status"; fi )
  👤 demo@bookkaro.dev / Demo@1234      🔑 admin@bookkaro.dev / Admin@1234

  Kafka UI: docker compose --profile tools up -d kafka-ui  ->  http://localhost:8090
  Logs: ./run.sh logs [booking-service]    Stop: ./run.sh stop    Fresh start: ./run.sh reset && ./run.sh
MSG
