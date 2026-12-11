#!/usr/bin/env bash
# One-time OpenBao setup, called by install.sh. Safe to run again: each step is skipped if already done.
#   1. initialise OpenBao and save the unseal key + root token to ~/.bookkaro/openbao-init.json
#   2. unseal it
#   3. let External Secrets log in (read-only) with its Kubernetes service account
#   4. create the app secrets with random passwords
# Secrets are always passed on stdin, never as command-line arguments.
set -euo pipefail
cd "$(dirname "$0")/../.."

DOMAIN=bookkaro-talha.duckdns.org
INIT_FILE="$HOME/.bookkaro/openbao-init.json"
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"

# Run the bao CLI inside the OpenBao pod, without a token
bao_anon() {
  kubectl -n openbao exec -i openbao-0 -- env BAO_ADDR=http://127.0.0.1:8200 bao "$@"
}
# Run the bao CLI as root. The token goes in as the first line of stdin, followed by any input for the command.
bao() {
  { echo "$ROOT_TOKEN"; cat; } | kubectl -n openbao exec -i openbao-0 -- \
    sh -c 'read -r BAO_TOKEN; export BAO_TOKEN BAO_ADDR=http://127.0.0.1:8200; exec bao "$@"' sh "$@"
}
# Read a value from the init file, e.g. read_init "d['root_token']"
read_init() { python3 -c "import json; d = json.load(open('$INIT_FILE')); print($1)"; }
# A value from .env on the server, if there is one
env_value() { [ -f .env ] && grep "^$1=" .env | tail -1 | cut -d= -f2- || true; }

echo "==> 1. Initialise"
# exit code: 0 = initialised, 2 = not yet
if ! bao_anon operator init -status </dev/null >/dev/null; then
  mkdir -p "$(dirname "$INIT_FILE")"
  chmod 700 "$(dirname "$INIT_FILE")"
  (umask 077; bao_anon operator init -key-shares=1 -key-threshold=1 -format=json </dev/null > "$INIT_FILE")
  echo "Saved the unseal key and root token to $INIT_FILE. Back this file up somewhere private."
fi
[ -f "$INIT_FILE" ] || { echo "OpenBao is initialised but $INIT_FILE is missing. Restore it from your backup."; exit 1; }
UNSEAL_KEY="$(read_init "d['unseal_keys_b64'][0]")"
ROOT_TOKEN="$(read_init "d['root_token']")"

echo "==> 2. Unseal"
# The unsealer CronJob (deploy/argocd/platform) reads the key from this Secret after restarts
kubectl -n openbao create secret generic openbao-unseal --from-file=key=<(printf '%s' "$UNSEAL_KEY") \
  --dry-run=client -o yaml | kubectl apply -f -
# exit code: 0 = unsealed, 2 = sealed
if ! bao_anon status </dev/null >/dev/null; then
  echo "$UNSEAL_KEY" | kubectl -n openbao exec -i openbao-0 -- \
    sh -c 'read -r KEY; BAO_ADDR=http://127.0.0.1:8200 bao operator unseal "$KEY" >/dev/null'
fi

echo "==> 3. Access for External Secrets"
bao secrets list </dev/null | grep -q '^secret/' || bao secrets enable -path=secret kv-v2 </dev/null
bao auth list </dev/null | grep -q '^kubernetes/' || bao auth enable kubernetes </dev/null
bao write auth/kubernetes/config kubernetes_host=https://kubernetes.default.svc:443 </dev/null
bao policy write bookkaro-read - <<'EOF'
path "secret/data/bookkaro/*"     { capabilities = ["read"] }
path "secret/metadata/bookkaro/*" { capabilities = ["read", "list"] }
EOF
bao write auth/kubernetes/role/external-secrets \
  bound_service_account_names=external-secrets bound_service_account_namespaces=external-secrets \
  policies=bookkaro-read ttl=1h </dev/null

echo "==> 4. App secrets"
if ! bao kv get secret/bookkaro/app </dev/null >/dev/null 2>&1; then
  ADMIN_PASSWORD="$(env_value DEMO_ADMIN_PASSWORD)"
  ADMIN_PASSWORD="${ADMIN_PASSWORD:-Adm-$(openssl rand -hex 8)}"
  bao kv put secret/bookkaro/app - >/dev/null <<EOF
{
  "JWT_SECRET": "$(openssl rand -hex 32)",
  "DB_PASSWORD": "$(openssl rand -hex 16)",
  "DEMO_ADMIN_PASSWORD": "$ADMIN_PASSWORD",
  "PUBLIC_URL": "https://$DOMAIN",
  "RAZORPAY_KEY_ID": "", "RAZORPAY_KEY_SECRET": "", "RAZORPAY_WEBHOOK_SECRET": "",
  "STRIPE_SECRET_KEY": "", "STRIPE_WEBHOOK_SECRET": "",
  "TMDB_API_KEY": ""
}
EOF
  echo "Created secret/bookkaro/app"
fi

if ! bao kv get secret/bookkaro/assistant </dev/null >/dev/null 2>&1; then
  GROQ_KEY="$(env_value GROQ_API_KEY)"
  if [ -z "$GROQ_KEY" ] && [ -r /dev/tty ]; then
    read -rsp "Groq API key for the AI assistant (free at console.groq.com), or Enter to skip: " GROQ_KEY </dev/tty || true
    echo
  fi
  if [ -n "$GROQ_KEY" ]; then
    bao kv put secret/bookkaro/assistant - >/dev/null <<EOF
{
  "AI_CHAT_PROVIDER": "openai",
  "AI_EMBEDDING_PROVIDER": "none",
  "AI_PROVIDER_LABEL": "groq",
  "OPENAI_API_KEY": "$GROQ_KEY",
  "OPENAI_BASE_URL": "https://api.groq.com/openai/v1",
  "OPENAI_CHAT_MODEL": "openai/gpt-oss-20b",
  "OPENAI_MODELS": "openai/gpt-oss-20b,openai/gpt-oss-120b"
}
EOF
  else
    echo '{"AI_CHAT_PROVIDER": "none", "AI_EMBEDDING_PROVIDER": "none"}' | bao kv put secret/bookkaro/assistant - >/dev/null
  fi
  echo "Created secret/bookkaro/assistant"
fi

# Ask External Secrets to copy the new values now instead of within 15 minutes (fails quietly if the app isn't deployed yet)
for secret in bookkaro-secrets assistant-settings; do
  kubectl -n bookkaro annotate externalsecret "$secret" force-sync="$(date +%s)" --overwrite 2>/dev/null || true
done

echo "OpenBao is ready. View or change secrets with: bash deploy/server/bao.sh kv get secret/bookkaro/app"
