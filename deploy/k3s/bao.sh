#!/usr/bin/env bash
# Run the OpenBao CLI as root on the server; the token is passed on stdin, not as an argument.
#   bash deploy/k3s/bao.sh kv get secret/bookkaro/app
#   bash deploy/k3s/bao.sh kv patch secret/bookkaro/assistant OPENAI_CHAT_MODEL=openai/gpt-oss-120b
# ESO picks up changes within 15 minutes; to apply immediately:
#   kubectl -n bookkaro annotate externalsecret bookkaro-secrets force-sync=$(date +%s) --overwrite
#   kubectl -n bookkaro rollout restart deploy
set -euo pipefail
INIT_FILE="$HOME/.bookkaro/openbao-init.json"
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"
[ -f "$INIT_FILE" ] || { echo "No $INIT_FILE - run deploy/k3s/openbao-init.sh first"; exit 1; }
TOKEN="$(python3 -c "import json; print(json.load(open('$INIT_FILE'))['root_token'])")"
printf '%s\n' "$TOKEN" | kubectl -n openbao exec -i openbao-0 -- \
  sh -c 'read -r BAO_TOKEN; export BAO_TOKEN BAO_ADDR=http://127.0.0.1:8200; exec bao "$@" </dev/null' sh "$@"
