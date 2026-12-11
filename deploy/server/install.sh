#!/usr/bin/env bash
# One-time setup of a fresh Oracle Linux server.
# It installs Kubernetes (k3s) and Argo CD, then Argo CD installs everything else from Git.
# Safe to run again. Run it on the server, from the repo folder:
#   bash deploy/server/install.sh
set -euo pipefail                      # stop at the first error
cd "$(dirname "$0")/../.."             # go to the repo root

ARGOCD_CHART_VERSION=10.2.3
DOMAIN=bookkaro-talha.duckdns.org
export KUBECONFIG="$HOME/.kube/config" # tells kubectl where the cluster is

# ---------------------------------------------------------------------------
echo "==> 1. Firewall"
# Let Kubernetes' internal networks through (pods use 10.42.x.x, services 10.43.x.x)
sudo firewall-cmd --permanent --zone=trusted --add-source=10.42.0.0/16 --add-source=10.43.0.0/16
# Open the web ports. (Oracle's security list in the console must allow 80 and 443 too.)
sudo firewall-cmd --permanent --add-service=http --add-service=https
sudo firewall-cmd --reload

# Oracle Linux runs nm-cloud-setup, which breaks pod networking. Turn it off.
if systemctl is-enabled nm-cloud-setup.service >/dev/null 2>&1; then
  sudo systemctl disable --now nm-cloud-setup.service nm-cloud-setup.timer
fi

# ---------------------------------------------------------------------------
echo "==> 2. Kubernetes (k3s)"
# k3s = a small, complete Kubernetes in one program. Includes Traefik (the ingress).
if ! command -v k3s >/dev/null; then
  curl -sfL https://get.k3s.io | sh -s - server --write-kubeconfig-mode 0600
fi
# Copy the cluster's login file so kubectl works for this user
mkdir -p "$HOME/.kube"
sudo cp /etc/rancher/k3s/k3s.yaml "$KUBECONFIG"
sudo chown "$USER" "$KUBECONFIG"
grep -qs KUBECONFIG "$HOME/.bashrc" || echo "export KUBECONFIG=$KUBECONFIG" >> "$HOME/.bashrc"
# Wait until the server reports Ready
until kubectl get nodes 2>/dev/null | grep -qw Ready; do sleep 3; done
kubectl get nodes

# ---------------------------------------------------------------------------
echo "==> 3. Argo CD"
# Helm installs packaged apps ("charts"). We use it once, for Argo CD.
if ! command -v helm >/dev/null; then
  curl -fsSL https://raw.githubusercontent.com/helm/helm/main/scripts/get-helm-3 | bash
fi
helm repo add argo https://argoproj.github.io/argo-helm --force-update
helm upgrade --install argocd argo/argo-cd --version "$ARGOCD_CHART_VERSION" \
  --namespace argocd --create-namespace -f deploy/server/argocd-values.yaml --wait --timeout 10m

# ---------------------------------------------------------------------------
echo "==> 4. Hand over to Git"
# From here on, Argo CD installs everything listed in deploy/argocd/apps/
kubectl apply -f deploy/argocd/root.yaml

# ---------------------------------------------------------------------------
echo "==> 5. Secrets (OpenBao)"
echo "Waiting for Argo CD to start OpenBao..."
until kubectl -n openbao get pod openbao-0 2>/dev/null | grep -q Running; do sleep 5; done
bash deploy/server/setup-openbao.sh

# ---------------------------------------------------------------------------
echo "==> 6. Waiting for the app (the first start can take 10 minutes)"
until kubectl get namespace bookkaro >/dev/null 2>&1; do sleep 5; done
for app in gateway identity-service catalog-service booking-service payment-service notification-service assistant-service; do
  kubectl -n bookkaro rollout status "deploy/$app" --timeout=15m || echo "$app is still starting"
done

cat <<EOF

Done. BookKaro is running.
  Site          https://$DOMAIN   (the certificate can take a few minutes)
  Admin login   admin@bookkaro.dev
                password: bash deploy/server/bao.sh kv get -field=DEMO_ADMIN_PASSWORD secret/bookkaro/app
  Check         kubectl -n bookkaro get pods
  Deploy        git push to main. CI builds the images, Argo CD rolls them out.
EOF
