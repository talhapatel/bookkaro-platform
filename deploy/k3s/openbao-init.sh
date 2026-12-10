#!/usr/bin/env bash
# =====================================================================================================
# One-time setup of OpenBao (the open-source Vault). Called by bootstrap.sh; safe to run again.
#
#   1. INIT     create the master key -> 1 unseal key + 1 root token, saved to ~/.bookkaro/openbao-init.json (chmod 600)
#   2. UNSEAL   give OpenBao the key so it can decrypt its data; also store the key for the auto-unseal job
#   3. ENGINES  a key/value store at "secret/" and the "kubernetes" login method
#   4. ACCESS   policy "bookkaro-read" (read secret/bookkaro/*) + role "external-secrets" (only ESO's service account)
#   5. SECRETS  secret/bookkaro/app and secret/bookkaro/assistant with RANDOM values - only if they don't exist yet
#               (reuses DEMO_ADMIN_PASSWORD and GROQ_API_KEY from the old Compose .env when it is there)
#
# Secrets never appear on a command line: they go to OpenBao through stdin.
# =====================================================================================================
set -euo pipefail
cd "$(dirname "$0")/../.."
NS=openbao
POD=openbao-0
STATE_DIR="$HOME/.bookkaro"
INIT_FILE="$STATE_DIR/openbao-init.json"
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"
say() { printf '\n\033[1;35m▶ %s\033[0m\n' "$*"; }
ok()  { printf '\033[32m✔\033[0m %s\n' "$*"; }
json() { python3 -c "import json,sys; print(json.load(sys.stdin)$1)"; }

# bao CLI inside the OpenBao pod. With a token: the token is sent as the first line of stdin, never as an argument.
bao_anon() { kubectl -n "$NS" exec -i "$POD" -- env BAO_ADDR=http://127.0.0.1:8200 bao "$@" </dev/null; }
bao() {
  { printf '%s\n' "$ROOT_TOKEN"; cat; } | kubectl -n "$NS" exec -i "$POD" -- \
    sh -c 'read -r BAO_TOKEN; export BAO_TOKEN BAO_ADDR=http://127.0.0.1:8200; exec bao "$@"' sh "$@"
}
random() { python3 -c "import secrets,string; a=string.ascii_letters+string.digits; print(''.join(secrets.choice(a) for _ in range($1)))"; }
env_value() { [ -f .env ] && grep -E "^$1=" .env | tail -1 | cut -d= -f2- || true; }

# ---------------------------------------------------------------- 1. init
status="$(bao_anon status -format=json 2>/dev/null || true)"   # exit code 2 = sealed, still prints JSON
[ -n "$status" ] || { echo "OpenBao is not answering yet: kubectl -n $NS get pods"; exit 1; }
if [ "$(printf '%s' "$status" | json "['initialized']")" = False ]; then
  say "Initialising OpenBao"
  mkdir -p "$STATE_DIR" && chmod 700 "$STATE_DIR"
  ( umask 077; bao_anon operator init -key-shares=1 -key-threshold=1 -format=json </dev/null > "$INIT_FILE" )
  ok "Unseal key and root token saved to $INIT_FILE - back this file up somewhere safe and private"
fi
[ -f "$INIT_FILE" ] || { echo "OpenBao is initialised but $INIT_FILE is missing - restore it from your backup"; exit 1; }
UNSEAL_KEY="$(json "['unseal_keys_b64'][0]" < "$INIT_FILE")"
ROOT_TOKEN="$(json "['root_token']" < "$INIT_FILE")"

# ---------------------------------------------------------------- 2. unseal (+ key for the auto-unseal CronJob)
kubectl -n "$NS" create secret generic openbao-unseal --from-file=key=<(printf '%s' "$UNSEAL_KEY") \
  --dry-run=client -o yaml | kubectl apply -f - >/dev/null
if [ "$(bao_anon status -format=json 2>/dev/null | json "['sealed']")" = True ]; then
  say "Unsealing"
  printf '%s' "$UNSEAL_KEY" | kubectl -n "$NS" exec -i "$POD" -- \
    sh -c 'read -r K || true; BAO_ADDR=http://127.0.0.1:8200 bao operator unseal "$K" >/dev/null'
fi
ok "OpenBao is unsealed"

# ---------------------------------------------------------------- 3. engines
bao secrets list -format=json </dev/null | grep -q '"secret/"' || bao secrets enable -path=secret kv-v2 </dev/null >/dev/null
bao auth list -format=json </dev/null | grep -q '"kubernetes/"' || bao auth enable kubernetes </dev/null >/dev/null
# Running inside the pod, OpenBao uses its own service account token and CA to ask Kubernetes "is this token real?"
bao write auth/kubernetes/config kubernetes_host=https://kubernetes.default.svc:443 </dev/null >/dev/null
ok "Key/value engine at secret/, Kubernetes login enabled"

# ---------------------------------------------------------------- 4. least-privilege access for ESO
printf '%s\n' \
  'path "secret/data/bookkaro/*"     { capabilities = ["read"] }' \
  'path "secret/metadata/bookkaro/*" { capabilities = ["read", "list"] }' \
  | bao policy write bookkaro-read - >/dev/null
bao write auth/kubernetes/role/external-secrets \
  bound_service_account_names=external-secrets bound_service_account_namespaces=external-secrets \
  policies=bookkaro-read ttl=1h </dev/null >/dev/null
ok "Policy bookkaro-read + role external-secrets (only ESO's service account can log in, read-only)"

# ---------------------------------------------------------------- 5. the secrets themselves (first time only)
if ! bao kv get -mount=secret bookkaro/app </dev/null >/dev/null 2>&1; then
  say "Writing secret/bookkaro/app (random values)"
  PUBLIC_IP="$(curl -fsS -m 5 https://checkip.amazonaws.com 2>/dev/null || echo localhost)"
  ADMIN="$(env_value DEMO_ADMIN_PASSWORD)"; ADMIN="${ADMIN:-Adm-$(random 16)}"
  DOMAIN="$(env_value DOMAIN)"
  python3 - "$(random 48)" "$(random 24)" "$ADMIN" "${DOMAIN:+https://$DOMAIN}" "http://$PUBLIC_IP" <<'PY' | bao kv put -mount=secret bookkaro/app - >/dev/null
import json, sys
jwt, db, admin, domain_url, ip_url = sys.argv[1:]
print(json.dumps({
    "JWT_SECRET": jwt, "DB_PASSWORD": db, "DEMO_ADMIN_PASSWORD": admin,
    "PUBLIC_URL": domain_url or ip_url,          # an environment ARGUMENT: where payment providers send users back
    "RAZORPAY_KEY_ID": "", "RAZORPAY_KEY_SECRET": "", "RAZORPAY_WEBHOOK_SECRET": "",
    "STRIPE_SECRET_KEY": "", "STRIPE_WEBHOOK_SECRET": "", "TMDB_API_KEY": "",
}))
PY
  ok "secret/bookkaro/app written"
fi
if ! bao kv get -mount=secret bookkaro/assistant </dev/null >/dev/null 2>&1; then
  GROQ="$(env_value GROQ_API_KEY)"
  if [ -z "$GROQ" ] && [ -r /dev/tty ]; then
    read -r -s -p "Groq API key for the AI assistant (free: https://console.groq.com/keys), Enter to skip: " GROQ </dev/tty || true; echo
  fi
  say "Writing secret/bookkaro/assistant"
  python3 - "$GROQ" <<'PY' | bao kv put -mount=secret bookkaro/assistant - >/dev/null
import json, sys
key = sys.argv[1]
settings = {"AI_CHAT_PROVIDER": "none", "AI_EMBEDDING_PROVIDER": "none"}
if key:
    settings.update({
        "AI_CHAT_PROVIDER": "openai", "AI_PROVIDER_LABEL": "groq", "OPENAI_API_KEY": key,
        "OPENAI_BASE_URL": "https://api.groq.com/openai/v1",
        "OPENAI_CHAT_MODEL": "openai/gpt-oss-20b",
        "OPENAI_MODELS": "openai/gpt-oss-20b,openai/gpt-oss-120b",
    })
print(json.dumps(settings))
PY
  ok "secret/bookkaro/assistant written (AI $( [ -n "$GROQ" ] && echo 'on, Groq' || echo off))"
fi

# Ask ESO to copy the values now instead of at its next refresh (ignored if the app isn't there yet).
for es in bookkaro-secrets assistant-settings; do
  kubectl -n bookkaro annotate externalsecret "$es" force-sync="$(date +%s)" --overwrite >/dev/null 2>&1 || true
done
ok "OpenBao ready. Read or change values with:  bash deploy/k3s/bao.sh kv get secret/bookkaro/app"
