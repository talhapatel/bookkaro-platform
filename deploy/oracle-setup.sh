#!/usr/bin/env bash
# =====================================================================================
# BookKaro on a FREE Oracle Cloud VM (Ampere A1 / ARM) - one command, safe to run again.
# Works on Ubuntu (user "ubuntu") and Oracle Linux (user "opc"), the two default images.
# Step-by-step guide with screenshots-in-words: docs/DEPLOY_FREE.md
#
# On the VM (after "ssh ubuntu@<public-ip>"):
#   curl -fsSL https://raw.githubusercontent.com/talhapatel/bookkaro-platform/main/deploy/oracle-setup.sh -o setup.sh
#   bash setup.sh
#
# What it does:
#   1. installs Docker (if missing) and adds 4 GB swap (safety net for the first build)
#   2. opens ports 80/443 in the VM's own firewall (Oracle's Ubuntu images block everything except SSH)
#   3. clones the repo (or pulls the latest code if it is already there)
#   4. creates .env with RANDOM secrets (JWT, database, admin password) - asks for your Groq key and domain once
#   5. starts everything:  ./run.sh --ai-groq --public    and prints your public URL
# Run it again any time to UPDATE to the latest code.
# =====================================================================================
set -euo pipefail
REPO="${REPO:-https://github.com/talhapatel/bookkaro-platform.git}"
DIR="${DIR:-$HOME/bookkaro-platform}"
say() { printf '\n\033[1;35m▶ %s\033[0m\n' "$*"; }
if command -v apt-get >/dev/null 2>&1; then PKG="apt-get"; else PKG="dnf"; fi   # Ubuntu vs Oracle Linux
install_pkg() { sudo DEBIAN_FRONTEND=noninteractive "$PKG" install -y -q "$@" >/dev/null; }

# ---------------------------------------------------------------- 1. Docker + swap
if ! command -v docker >/dev/null 2>&1; then
  say "Installing Docker"
  if [ "$PKG" = apt-get ]; then
    curl -fsSL https://get.docker.com | sudo sh
  else
    # Oracle Linux = RHEL-compatible: Docker's RHEL repository
    install_pkg dnf-plugins-core
    sudo dnf config-manager --add-repo https://download.docker.com/linux/rhel/docker-ce.repo
    install_pkg docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
  fi
fi
sudo systemctl enable --now docker
sudo usermod -aG docker "$USER"
if [ "$(swapon --show | wc -l)" -eq 0 ]; then
  say "Adding 4 GB swap"
  sudo fallocate -l 4G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile >/dev/null && sudo swapon /swapfile
  echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
fi

# ---------------------------------------------------------------- 2. VM firewall: allow HTTP + HTTPS
# (You ALSO need an ingress rule in Oracle's Security List - see docs/DEPLOY_FREE.md step 3.)
if command -v firewall-cmd >/dev/null 2>&1 && sudo firewall-cmd --state >/dev/null 2>&1; then
  say "Opening ports 80 and 443 (firewalld)"                       # Oracle Linux
  sudo firewall-cmd --permanent --add-service=http --add-service=https >/dev/null
  sudo firewall-cmd --reload >/dev/null
elif ! sudo iptables -C INPUT -p tcp -m multiport --dports 80,443 -m conntrack --ctstate NEW -j ACCEPT 2>/dev/null; then
  say "Opening ports 80 and 443 (iptables)"                        # Ubuntu
  sudo iptables -I INPUT 1 -p tcp -m multiport --dports 80,443 -m conntrack --ctstate NEW -j ACCEPT
  command -v netfilter-persistent >/dev/null 2>&1 || install_pkg iptables-persistent
  sudo netfilter-persistent save >/dev/null
fi

# ---------------------------------------------------------------- 3. code
if [ -d "$DIR/.git" ]; then
  say "Updating the code in $DIR"
  git -C "$DIR" pull --ff-only
else
  say "Cloning $REPO"
  command -v git >/dev/null 2>&1 || install_pkg git
  git clone "$REPO" "$DIR"
fi
cd "$DIR"

# ---------------------------------------------------------------- 4. .env with random secrets (only the first time)
if [ ! -f .env ]; then
  say "Creating .env (random secrets)"
  secret() { openssl rand -base64 "$1" | tr -d '/+=\n' | cut -c1-"$2"; }
  ADMIN_PASSWORD="Adm-$(secret 18 16)"
  GROQ=""; DOMAIN_IN=""
  if [ -r /dev/tty ]; then
    read -r -p "Groq API key for the AI assistant (free: https://console.groq.com/keys), Enter to skip: " GROQ </dev/tty || true
    read -r -p "Your domain, e.g. bookkaro-you.duckdns.org (Enter = no domain, use a free Cloudflare tunnel URL): " DOMAIN_IN </dev/tty || true
  fi
  umask 077
  cat > .env <<ENV
# Created by deploy/oracle-setup.sh - keep this file private (it is in .gitignore).
JWT_SECRET=$(secret 48 48)
DB_PASSWORD=$(secret 24 24)
DEMO_ADMIN_PASSWORD=${ADMIN_PASSWORD}
GROQ_API_KEY=${GROQ}
DOMAIN=${DOMAIN_IN}
ENV
  echo "Admin login for YOUR demo: admin@bookkaro.dev / ${ADMIN_PASSWORD}   (also in $DIR/.env)"
fi

# ---------------------------------------------------------------- 5. start
AI_FLAG=""; grep -q '^GROQ_API_KEY=.\+' .env && AI_FLAG="--ai-groq"
say "Starting BookKaro (first build on a 2-CPU VM: ~20-30 min; updates: a few minutes)"
# 'sg docker' runs the command with the docker group active, so no logout/login is needed after usermod
sg docker -c "./run.sh $AI_FLAG --public"
