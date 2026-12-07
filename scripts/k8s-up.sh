#!/usr/bin/env bash
# Deploy BookKaro to a LOCAL Kubernetes cluster (Docker Desktop, kind or minikube).
#   scripts/k8s-up.sh          # without the local LLM
#   scripts/k8s-up.sh ai       # with Ollama + the AI assistant (needs ~6 GB RAM for Docker)
set -euo pipefail
cd "$(dirname "$0")/.."
OVERLAY="k8s/overlays/local"; [ "${1:-}" = "ai" ] && OVERLAY="k8s/overlays/local-ai"

echo "▶ Cluster: $(kubectl config current-context)"

echo "▶ 1/4 Building images (the cluster runs THESE images)"
docker build -t bookkaro-backend:local backend
docker build -t bookkaro-frontend:local frontend

# Docker Desktop shares images with its cluster. kind / minikube have their own image store:
case "$(kubectl config current-context)" in
  kind-*)   echo "▶ Loading images into kind";     kind load docker-image bookkaro-backend:local bookkaro-frontend:local --name "$(kubectl config current-context | sed 's/^kind-//')" ;;
  minikube) echo "▶ Loading images into minikube"; minikube image load bookkaro-backend:local; minikube image load bookkaro-frontend:local ;;
esac

echo "▶ 2/4 Applying $OVERLAY"
kubectl apply -k "$OVERLAY"

echo "▶ 3/4 Waiting for the data stores"
kubectl -n bookkaro rollout status statefulset/postgres --timeout=180s
kubectl -n bookkaro rollout status statefulset/kafka --timeout=180s

echo "▶ 4/4 Waiting for the app (first start runs Flyway + demo data, ~1-2 min)"
kubectl -n bookkaro rollout status deployment/backend --timeout=300s
kubectl -n bookkaro rollout status deployment/frontend --timeout=120s

kubectl -n bookkaro get pods
cat <<MSG

✅ BookKaro is running on Kubernetes
   Web app ...... http://localhost:30080        (minikube: run "minikube service -n bookkaro frontend")
   Grafana ...... kubectl -n bookkaro port-forward svc/observability 3001:3000  ->  http://localhost:3001
   API direct ... kubectl -n bookkaro port-forward svc/backend 8080:8080        ->  http://localhost:8080/swagger-ui.html
   Watch pods ... kubectl -n bookkaro get pods -w
   Remove all ... scripts/k8s-down.sh
MSG
