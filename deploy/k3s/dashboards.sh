#!/usr/bin/env bash
# Port-forward the admin UIs to the server's localhost. Tunnel from your machine first:
#   ssh -L 8080:localhost:8080 -L 8200:localhost:8200 opc@<server-ip>
set -euo pipefail
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"
ARGO_PW="$(kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' 2>/dev/null | base64 -d || true)"
cat <<EOF
  Argo CD     http://localhost:8080   user admin / ${ARGO_PW:-"(initial password already removed - use the one you set)"}
  OpenBao     http://localhost:8200   method Token, token = root_token in ~/.bookkaro/openbao-init.json
  Grafana     not on this server: https://grafana.com -> your stack (set up with deploy/k3s/grafana-cloud.sh)
EOF
kubectl -n argocd port-forward svc/argocd-server 8080:80 >/dev/null &
kubectl -n openbao port-forward svc/openbao 8200:8200 >/dev/null &
trap 'kill $(jobs -p) 2>/dev/null' EXIT INT TERM
wait
