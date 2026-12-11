#!/usr/bin/env bash
# Opens the Argo CD and OpenBao web UIs on the server's localhost (they are not public).
# First connect from your laptop with port forwarding:
#   ssh -L 8080:localhost:8080 -L 8200:localhost:8200 opc@<server-ip>
# then run on the server: bash deploy/server/dashboards.sh
set -euo pipefail
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"

ARGOCD_PASSWORD="$(kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' 2>/dev/null | base64 -d || true)"
echo "Argo CD   http://localhost:8080   user: admin   password: ${ARGOCD_PASSWORD:-the one you set}"
echo "OpenBao   http://localhost:8200   token: root_token in ~/.bookkaro/openbao-init.json"
echo "Press Ctrl+C to stop."

kubectl -n argocd port-forward svc/argocd-server 8080:80 >/dev/null &
kubectl -n openbao port-forward svc/openbao 8200:8200 >/dev/null &
trap 'kill $(jobs -p) 2>/dev/null' EXIT
wait
