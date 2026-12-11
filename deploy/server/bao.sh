#!/usr/bin/env bash
# Run any OpenBao command as root on the server. Examples:
#   bash deploy/server/bao.sh kv get secret/bookkaro/app
#   bash deploy/server/bao.sh kv patch secret/bookkaro/assistant OPENAI_CHAT_MODEL=openai/gpt-oss-120b
# The app picks up a change within 15 minutes. To apply it now:
#   kubectl -n bookkaro annotate externalsecret bookkaro-secrets force-sync=$(date +%s) --overwrite
#   kubectl -n bookkaro rollout restart deploy
set -euo pipefail
INIT_FILE="$HOME/.bookkaro/openbao-init.json"
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"

[ -f "$INIT_FILE" ] || { echo "$INIT_FILE not found. Run deploy/server/setup-openbao.sh first."; exit 1; }
ROOT_TOKEN="$(python3 -c "import json; print(json.load(open('$INIT_FILE'))['root_token'])")"

# the token goes in on stdin so it doesn't show up in the process list
echo "$ROOT_TOKEN" | kubectl -n openbao exec -i openbao-0 -- \
  sh -c 'read -r BAO_TOKEN; export BAO_TOKEN BAO_ADDR=http://127.0.0.1:8200; exec bao "$@" </dev/null' sh "$@"
