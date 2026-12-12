#!/usr/bin/env bash
set -euo pipefail
export PATH="/usr/local/bin:$PATH"

deploy_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
secret_file="${1:-}"
k3s_version='v1.35.11+k3s1'
helm_version='v3.21.3'
argocd_chart_version='10.2.3'
cert_manager_chart_version='v1.21.3'

if (( EUID != 0 )) || [[ "$(uname -s)" != Linux || "$(uname -m)" != aarch64 ]]; then
  echo "Run with sudo on the ARM64 Linux VM." >&2
  exit 1
fi

if command -v dnf >/dev/null; then
  dnf install -y ca-certificates curl gzip tar jq
else
  apt-get update
  apt-get install -y ca-certificates curl gzip tar jq
fi

work_dir="$(mktemp -d)"
trap 'rm -rf "$work_dir"' EXIT

if ! systemctl cat k3s.service >/dev/null 2>&1; then
  curl -fsSLo "$work_dir/install-k3s.sh" https://get.k3s.io
  INSTALL_K3S_VERSION="$k3s_version" sh "$work_dir/install-k3s.sh" server --secrets-encryption
fi
systemctl enable --now k3s
export KUBECONFIG=/etc/rancher/k3s/k3s.yaml
kubectl wait node --all --for=condition=Ready --timeout=5m

if [[ -n "$(kubectl get crd applications.argoproj.io --ignore-not-found -o name)" ]] &&
   [[ -n "$(kubectl -n argocd get application/root --ignore-not-found -o name)" ]]; then
  echo "This VM still has the legacy root application. Follow the migration in docs/DEPLOY.md." >&2
  exit 1
fi

if ! command -v helm >/dev/null; then
  archive="helm-${helm_version}-linux-arm64.tar.gz"
  (
    cd "$work_dir"
    curl -fsSLO "https://get.helm.sh/$archive"
    curl -fsSLO "https://get.helm.sh/$archive.sha256sum"
    sha256sum -c "$archive.sha256sum"
    tar xzf "$archive" linux-arm64/helm
    install -m 0755 linux-arm64/helm /usr/local/bin/helm
  )
fi

kubectl apply -f "$deploy_dir/kubernetes/namespace.yaml"
for name in bookkaro-secrets assistant-settings; do
  if [[ -n "$(kubectl -n bookkaro get "secret/$name" --ignore-not-found -o name)" ]]; then
    continue
  fi
  if [[ ! -f "$secret_file" ]] || grep -q REPLACE_ME "$secret_file"; then
    echo "Supply a private secret YAML file with all placeholders filled in." >&2
    exit 1
  fi
  kubectl create --dry-run=client -f "$secret_file" -o json |
    jq -es --arg name "$name" '
      [.[] | if .kind == "List" then .items[] else . end |
        select(.kind == "Secret" and .metadata.name == $name and .metadata.namespace == "bookkaro")]
      | select(length == 1) | .[0]
    ' | kubectl -n bookkaro create -f -
done

helm upgrade --install argocd argo-cd \
  --repo https://argoproj.github.io/argo-helm --version "$argocd_chart_version" \
  --namespace argocd --create-namespace -f "$deploy_dir/server/argocd-values.yaml" \
  --wait --timeout 10m
helm upgrade --install cert-manager cert-manager \
  --repo https://charts.jetstack.io --version "$cert_manager_chart_version" \
  --namespace cert-manager --create-namespace -f "$deploy_dir/server/cert-manager-values.yaml" \
  --wait --timeout 10m
kubectl apply -f "$deploy_dir/argocd/cluster-issuer.yaml"
kubectl wait clusterissuer/letsencrypt --for=condition=Ready --timeout=5m
kubectl apply -f "$deploy_dir/argocd/application.yaml"

apps=(frontend gateway identity-service catalog-service booking-service payment-service notification-service assistant-service)
deployments=("${apps[@]/#/deployment/}")
for deployment in "${deployments[@]}"; do
  kubectl -n bookkaro wait --for=create "$deployment" --timeout=5m
  kubectl -n bookkaro rollout status "$deployment" --timeout=15m
done
kubectl -n bookkaro wait certificate/bookkaro-tls --for=create --timeout=5m
kubectl -n bookkaro wait certificate/bookkaro-tls --for=condition=Ready --timeout=10m
