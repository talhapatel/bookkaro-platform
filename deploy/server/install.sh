#!/usr/bin/env bash
# Sets up a fresh server: k3s, Argo CD, then lets Argo CD install everything else from git.
# Safe to run again. Run from the repo root on the server:
#   bash deploy/server/install.sh
set -euo pipefail
cd "$(dirname "$0")/../.."

ARGOCD_CHART_VERSION=10.2.3
DOMAIN=bookkaro-talha.duckdns.org
export KUBECONFIG="$HOME/.kube/config"

echo "==> Firewall: allow pod/service networks and ports 80, 443"
# k3s uses 10.42.0.0/16 for pods and 10.43.0.0/16 for services
if command -v firewall-cmd >/dev/null && sudo firewall-cmd --state >/dev/null 2>&1; then
  sudo firewall-cmd --permanent --zone=trusted --add-source=10.42.0.0/16 --add-source=10.43.0.0/16
  sudo firewall-cmd --permanent --add-service=http --add-service=https
  sudo firewall-cmd --reload
else
  for cidr in 10.42.0.0/16 10.43.0.0/16; do
    sudo iptables -C FORWARD -s "$cidr" -j ACCEPT 2>/dev/null || sudo iptables -I FORWARD -s "$cidr" -j ACCEPT
    sudo iptables -C FORWARD -d "$cidr" -j ACCEPT 2>/dev/null || sudo iptables -I FORWARD -d "$cidr" -j ACCEPT
    sudo iptables -C INPUT -s "$cidr" -j ACCEPT 2>/dev/null || sudo iptables -I INPUT -s "$cidr" -j ACCEPT
  done
  sudo iptables -C INPUT -p tcp -m multiport --dports 80,443 -j ACCEPT 2>/dev/null \
    || sudo iptables -I INPUT -p tcp -m multiport --dports 80,443 -j ACCEPT
fi
# Oracle Linux: nm-cloud-setup breaks pod networking (see the k3s docs)
if systemctl is-enabled nm-cloud-setup.service >/dev/null 2>&1; then
  sudo systemctl disable --now nm-cloud-setup.service nm-cloud-setup.timer
  echo "Disabled nm-cloud-setup. If pods can't reach each other, reboot once."
fi

echo "==> k3s"
if ! command -v k3s >/dev/null; then
  curl -sfL https://get.k3s.io | INSTALL_K3S_CHANNEL=stable sh -s - server --write-kubeconfig-mode 0600
fi
mkdir -p "$HOME/.kube"
sudo cp /etc/rancher/k3s/k3s.yaml "$KUBECONFIG"
sudo chown "$USER" "$KUBECONFIG"
grep -qs KUBECONFIG "$HOME/.bashrc" || echo "export KUBECONFIG=$KUBECONFIG" >> "$HOME/.bashrc"
command -v kubectl >/dev/null || sudo ln -s "$(command -v k3s)" /usr/local/bin/kubectl
until kubectl get nodes 2>/dev/null | grep -qw Ready; do sleep 3; done
kubectl get nodes

echo "==> Argo CD"
if ! command -v helm >/dev/null; then
  curl -fsSL https://raw.githubusercontent.com/helm/helm/main/scripts/get-helm-3 | bash
fi
helm repo add argo https://argoproj.github.io/argo-helm --force-update
helm upgrade --install argocd argo/argo-cd --version "$ARGOCD_CHART_VERSION" \
  --namespace argocd --create-namespace -f deploy/server/argocd-values.yaml --wait --timeout 10m

echo "==> Hand over to Argo CD (it installs everything in deploy/argocd/apps)"
kubectl apply -f deploy/argocd/root.yaml

echo "==> OpenBao (secrets)"
echo "Waiting for Argo CD to start OpenBao..."
until kubectl -n openbao get pod openbao-0 2>/dev/null | grep -q Running; do sleep 5; done
bash deploy/server/setup-openbao.sh

echo "==> Waiting for the app (first start can take 10 minutes)"
until kubectl get namespace bookkaro >/dev/null 2>&1; do sleep 5; done
for app in gateway identity-service catalog-service booking-service payment-service notification-service assistant-service; do
  kubectl -n bookkaro rollout status "deploy/$app" --timeout=15m || echo "$app is still starting: kubectl -n bookkaro get pods"
done

cat <<EOF

Done. BookKaro is running.
  Site          https://$DOMAIN  (certificate can take a few minutes)
  Admin login   admin@bookkaro.dev, password:
                bash deploy/server/bao.sh kv get -field=DEMO_ADMIN_PASSWORD secret/bookkaro/app
  Argo CD UI    kubectl -n argocd port-forward svc/argocd-server 8080:80  (through an SSH tunnel, see deploy/README.md)
  Deploy        git push to main. CI builds the images, Argo CD rolls them out.
EOF
