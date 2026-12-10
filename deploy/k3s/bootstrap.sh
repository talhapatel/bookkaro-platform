#!/usr/bin/env bash
# =====================================================================================================
# BookKaro "like production" on the FREE Oracle Cloud VM: Kubernetes (k3s) + GitOps (Argo CD) + Vault (OpenBao).
# Run ONCE on the server, from the repo folder:   bash deploy/k3s/bootstrap.sh
# Safe to run again (every step checks first). The full story: docs/PRODUCTION_DEPLOY.md
#
#   1. stops the Docker Compose demo (frees memory and ports 80/443)
#   2. lets Kubernetes' pod and service networks through the VM firewall
#   3. installs k3s: a small, certified Kubernetes (Traefik ingress, local volumes, metrics-server included)
#   4. installs Helm and Argo CD
#   5. applies gitops/root.yaml - from now on Argo CD installs everything else FROM GIT:
#        External Secrets Operator, OpenBao, the secret store, and BookKaro itself
#   6. initialises OpenBao (once) and writes random secrets into it   -> deploy/k3s/openbao-init.sh
#   7. waits for the app and prints how to reach it
# After this, you never run kubectl apply by hand: push to main and Argo CD deploys.
# =====================================================================================================
set -euo pipefail
cd "$(dirname "$0")/../.."
ARGOCD_CHART_VERSION="${ARGOCD_CHART_VERSION:-10.2.3}"
say()  { printf '\n\033[1;35m▶ %s\033[0m\n' "$*"; }
ok()   { printf '\033[32m✔\033[0m %s\n' "$*"; }
warn() { printf '\033[33m!\033[0m %s\n' "$*"; }

# ---------------------------------------------------------------- 1. the old Compose demo
if command -v docker >/dev/null 2>&1 && [ -n "$(sudo docker ps -q --filter label=com.docker.compose.project=bookkaro)" ]; then
  say "Stopping the old Docker Compose demo (its data stays in Docker volumes)"
  sudo docker ps -q --filter label=com.docker.compose.project=bookkaro | xargs sudo docker update --restart=no >/dev/null
  sudo docker ps -q --filter label=com.docker.compose.project=bookkaro | xargs sudo docker stop >/dev/null
fi

# ---------------------------------------------------------------- 2. firewall
# k3s networks: pods get 10.42.x.x, services 10.43.x.x. Oracle's images block forwarded traffic by default.
if command -v firewall-cmd >/dev/null 2>&1 && sudo firewall-cmd --state >/dev/null 2>&1; then
  say "Firewall (firewalld): trust the cluster networks, open 80/443"
  sudo firewall-cmd --permanent --zone=trusted --add-source=10.42.0.0/16 >/dev/null
  sudo firewall-cmd --permanent --zone=trusted --add-source=10.43.0.0/16 >/dev/null
  sudo firewall-cmd --permanent --add-service=http --add-service=https >/dev/null
  sudo firewall-cmd --reload >/dev/null
else
  say "Firewall (iptables): trust the cluster networks, open 80/443"
  for cidr in 10.42.0.0/16 10.43.0.0/16; do
    for chain in INPUT FORWARD; do
      sudo iptables -C "$chain" -s "$cidr" -j ACCEPT 2>/dev/null || sudo iptables -I "$chain" 1 -s "$cidr" -j ACCEPT
    done
    sudo iptables -C FORWARD -d "$cidr" -j ACCEPT 2>/dev/null || sudo iptables -I FORWARD 1 -d "$cidr" -j ACCEPT
  done
  sudo iptables -C INPUT -p tcp -m multiport --dports 80,443 -j ACCEPT 2>/dev/null \
    || sudo iptables -I INPUT 1 -p tcp -m multiport --dports 80,443 -j ACCEPT
  if command -v netfilter-persistent >/dev/null 2>&1; then sudo netfilter-persistent save >/dev/null; fi
fi
# RHEL-family images: NetworkManager's cloud setup rewrites routes and breaks pod networking (k3s docs).
if systemctl is-enabled nm-cloud-setup.service >/dev/null 2>&1; then
  sudo systemctl disable --now nm-cloud-setup.service nm-cloud-setup.timer >/dev/null 2>&1 || true
  warn "Disabled nm-cloud-setup. If pods cannot reach each other later, reboot once: sudo reboot"
fi

# ---------------------------------------------------------------- 3. k3s
if ! command -v k3s >/dev/null 2>&1; then
  say "Installing k3s (Kubernetes)"
  curl -sfL https://get.k3s.io | INSTALL_K3S_CHANNEL=stable sh -s - server --write-kubeconfig-mode 0600
fi
mkdir -p "$HOME/.kube"
# shellcheck disable=SC2024  # on purpose: root reads, the file belongs to you
sudo cat /etc/rancher/k3s/k3s.yaml > "$HOME/.kube/config"
chmod 600 "$HOME/.kube/config"
export KUBECONFIG="$HOME/.kube/config"
grep -q 'KUBECONFIG=' "$HOME/.bashrc" 2>/dev/null || echo 'export KUBECONFIG="$HOME/.kube/config"' >> "$HOME/.bashrc"
command -v kubectl >/dev/null 2>&1 || sudo ln -sf "$(command -v k3s)" /usr/local/bin/kubectl
# A fresh k3s needs a few seconds before its node even exists; "kubectl wait" fails if there is none yet.
for _ in $(seq 1 60); do kubectl get nodes --no-headers 2>/dev/null | grep -q . && break; sleep 3; done
kubectl wait --for=condition=Ready node --all --timeout=180s >/dev/null
ok "Kubernetes is up: $(kubectl get nodes -o jsonpath='{.items[0].status.nodeInfo.kubeletVersion}')"

# ---------------------------------------------------------------- 4. Helm + Argo CD
if ! command -v helm >/dev/null 2>&1; then
  say "Installing Helm"
  curl -fsSL https://raw.githubusercontent.com/helm/helm/main/scripts/get-helm-3 | bash >/dev/null
fi
say "Installing Argo CD (chart $ARGOCD_CHART_VERSION)"
helm repo add argo https://argoproj.github.io/argo-helm >/dev/null 2>&1 || true
helm repo update argo >/dev/null
helm upgrade --install argocd argo/argo-cd --version "$ARGOCD_CHART_VERSION" \
  --namespace argocd --create-namespace -f deploy/k3s/argocd-values.yaml --wait --timeout 10m >/dev/null
ok "Argo CD is running"

# ---------------------------------------------------------------- 5. hand over to GitOps
say "Applying gitops/root.yaml - Argo CD now installs everything else from git"
kubectl apply -f gitops/root.yaml >/dev/null

# ---------------------------------------------------------------- 6. OpenBao
say "Waiting for OpenBao to start (Argo CD installs it first; a few minutes on the first run)"
for _ in $(seq 1 120); do
  [ "$(kubectl -n openbao get pod openbao-0 -o jsonpath='{.status.phase}' 2>/dev/null)" = Running ] && break
  sleep 5
done
bash deploy/k3s/openbao-init.sh

# ---------------------------------------------------------------- 7. the app
say "Waiting for BookKaro (first start pulls images and starts 6 JVMs: up to 10 minutes)"
for _ in $(seq 1 120); do kubectl get ns bookkaro >/dev/null 2>&1 && break; sleep 5; done
kubectl -n bookkaro rollout status deploy/gateway --timeout=15m >/dev/null 2>&1 || warn "gateway not ready yet"
for d in identity-service catalog-service booking-service payment-service notification-service assistant-service; do
  kubectl -n bookkaro rollout status "deploy/$d" --timeout=10m >/dev/null 2>&1 && ok "$d" || warn "$d still starting: kubectl -n bookkaro get pods"
done

PUBLIC_IP="$(curl -fsS -m 5 https://checkip.amazonaws.com 2>/dev/null || echo '<server-ip>')"
DOMAIN="$(grep -m1 -o 'value: [a-z0-9.-]*\.[a-z]*$' k8s/components/https-domain/kustomization.yaml | cut -d' ' -f2 || true)"
TUNNEL="$(kubectl -n bookkaro logs deploy/cloudflared 2>/dev/null | grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' | tail -1 || true)"
cat <<EOF

$(printf '\033[1;32m')BookKaro runs on Kubernetes, deployed by Argo CD, with secrets from OpenBao.$(printf '\033[0m')

  App                https://${DOMAIN:-<your domain>}/   (certificate: 1-3 minutes after the first start)
  Backup link        ${TUNNEL:-kubectl -n bookkaro logs deploy/cloudflared | grep trycloudflare}
  Admin login        admin@bookkaro.dev / see: bash deploy/k3s/bao.sh kv get -field=DEMO_ADMIN_PASSWORD secret/bookkaro/app

  Dashboards (from your laptop, through SSH - nothing is exposed to the internet):
    ssh -L 8080:localhost:8080 -L 8200:localhost:8200 $(whoami)@${PUBLIC_IP}
    then on the server:   bash deploy/k3s/dashboards.sh
    Argo CD   http://localhost:8080   user admin, password printed by dashboards.sh
    OpenBao   http://localhost:8200   token in ~/.bookkaro/openbao-init.json

  Deploy a change:   git push to main -> CI builds images -> CI commits the new tags -> Argo CD rolls out
EOF
