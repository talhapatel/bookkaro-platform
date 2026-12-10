#!/usr/bin/env bash
# Run the OpenBao CLI as admin, on the server, without typing the root token:
#   bash deploy/k3s/bao.sh kv get secret/bookkaro/app
#   bash deploy/k3s/bao.sh kv get -field=DEMO_ADMIN_PASSWORD secret/bookkaro/app
#   bash deploy/k3s/bao.sh kv patch secret/bookkaro/assistant OPENAI_CHAT_MODEL=openai/gpt-oss-120b
#   bash deploy/k3s/bao.sh kv metadata get secret/bookkaro/app      (every version is kept: kv rollback works)
# After a change: ESO copies it within 15 minutes (or force it, below), then restart the pods that read it:
#   kubectl -n bookkaro annotate externalsecret bookkaro-secrets force-sync=$(date +%s) --overwrite
#   kubectl -n bookkaro rollout restart deploy
# The token travels on stdin, so it never shows in "ps" or the shell history.
set -euo pipefail
INIT_FILE="$HOME/.bookkaro/openbao-init.json"
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"
[ -f "$INIT_FILE" ] || { echo "No $INIT_FILE - run deploy/k3s/openbao-init.sh first"; exit 1; }
TOKEN="$(python3 -c "import json; print(json.load(open('$INIT_FILE'))['root_token'])")"
printf '%s\n' "$TOKEN" | kubectl -n openbao exec -i openbao-0 -- \
  sh -c 'read -r BAO_TOKEN; export BAO_TOKEN BAO_ADDR=http://127.0.0.1:8200; exec bao "$@" </dev/null' sh "$@"
