#!/usr/bin/env bash
# Deploy BookKaro to a LOCAL Kubernetes cluster (Docker Desktop, kind or minikube).
#   scripts/k8s-up.sh          # without the local LLM
#   scripts/k8s-up.sh ai       # with Ollama + the AI assistant (needs ~10 GB RAM for Docker)
set -euo pipefail
cd "$(dirname "$0")/.."
OVERLAY="k8s/overlays/local"; [ "${1:-}" = "ai" ] && OVERLAY="k8s/overlays/local-ai"
SERVICES=(identity-service catalog-service booking-service payment-service notification-service assistant-service)
IMAGES=()

echo "▶ Cluster: $(kubectl config current-context)"

echo "▶ 1/4 Building 8 images (the cluster runs THESE images)"
for svc in "${SERVICES[@]}"; do
  docker build -q --build-arg SERVICE="$svc" -t "bookkaro-$svc:local" backend >/dev/null && echo "   built bookkaro-$svc:local"
  IMAGES+=("bookkaro-$svc:local")
done
docker build -q -t bookkaro-frontend:local frontend >/dev/null && echo "   built bookkaro-frontend:local"
docker build -q -t bookkaro-gateway:local gateway >/dev/null && echo "   built bookkaro-gateway:local"
IMAGES+=(bookkaro-frontend:local bookkaro-gateway:local)

# Docker Desktop shares images with its cluster. kind / minikube have their own image store:
case "$(kubectl config current-context)" in
  kind-*)   echo "▶ Loading images into kind";     kind load docker-image "${IMAGES[@]}" --name "$(kubectl config current-context | sed 's/^kind-//')" ;;
  minikube) echo "▶ Loading images into minikube"; for image in "${IMAGES[@]}"; do minikube image load "$image"; done ;;
esac

echo "▶ 2/4 Applying $OVERLAY"
kubectl apply -k "$OVERLAY"

echo "▶ 3/4 Waiting for the data stores"
kubectl -n bookkaro rollout status statefulset/postgres --timeout=180s
kubectl -n bookkaro rollout status statefulset/kafka --timeout=180s

echo "▶ 4/4 Waiting for the services (first start runs Flyway + demo data, ~2-3 min)"
for svc in "${SERVICES[@]}"; do
  kubectl -n bookkaro rollout status "deployment/$svc" --timeout=400s
done
kubectl -n bookkaro rollout status deployment/frontend --timeout=120s
kubectl -n bookkaro rollout status deployment/gateway --timeout=120s

kubectl -n bookkaro get pods
cat <<MSG

✅ BookKaro is running on Kubernetes
   Web app + API .. http://localhost:30080        (minikube: run "minikube service -n bookkaro gateway")
   Grafana ........ kubectl -n bookkaro port-forward svc/observability 3001:3000  ->  http://localhost:3001
   One service .... kubectl -n bookkaro port-forward svc/booking-service 8083:8083  ->  http://localhost:8083/swagger-ui.html
   Logs ........... kubectl -n bookkaro logs -f deploy/booking-service
   Watch pods ..... kubectl -n bookkaro get pods -w
   Remove all ..... scripts/k8s-down.sh
MSG
