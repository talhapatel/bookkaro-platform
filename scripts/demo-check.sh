#!/usr/bin/env bash
# Checks everything is ready before a demo: the live site, git, and the server's pods (if `ssh bookkaro` works).
#   scripts/demo-check.sh [site-url]
set -uo pipefail
SITE="${1:-https://bookkaro-talha.duckdns.org}"
HOST="${SITE#https://}"
SSH_TARGET="${SSH_TARGET:-bookkaro}"
FAILED=0

ok()   { echo "  OK    $*"; }
fail() { echo "  FAIL  $*"; FAILED=1; }

echo "== Live site: $SITE"
status=$(curl -s -o /dev/null -w '%{http_code}' --max-time 15 "$SITE/gateway/health")
if [ "$status" = 200 ]; then ok "gateway is up"; else fail "gateway returned HTTP $status"; fi

cities=$(curl -s --max-time 15 "$SITE/api/v1/cities" \
  | python3 -c "import json,sys; print(', '.join(c['name'] for c in json.load(sys.stdin)))" 2>/dev/null)
if [ -n "$cities" ]; then ok "catalog has data: $cities"; else fail "no cities from the catalog API"; fi

version=$(curl -s --max-time 15 "$SITE/version.json")
if [ -n "$version" ]; then ok "version: $version"; else fail "no /version.json"; fi

expires=$(echo | openssl s_client -servername "$HOST" -connect "$HOST:443" 2>/dev/null \
  | openssl x509 -noout -enddate 2>/dev/null | cut -d= -f2)
if [ -n "$expires" ]; then ok "certificate valid until $expires"; else fail "could not read the certificate"; fi

echo "== Git"
git fetch -q origin main
behind=$(git rev-list --count HEAD..origin/main)
ahead=$(git rev-list --count origin/main..HEAD)
if [ "$behind" = 0 ]; then ok "up to date with GitHub"; else fail "$behind commit(s) behind GitHub, run git pull"; fi
if [ "$ahead" != 0 ]; then echo "  note  $ahead commit(s) not pushed yet"; fi
if [ -n "$(git status --porcelain)" ]; then echo "  note  you have uncommitted changes"; fi

echo "== Server (ssh $SSH_TARGET)"
if ssh -o BatchMode=yes -o ConnectTimeout=5 "$SSH_TARGET" true 2>/dev/null; then
  ssh "$SSH_TARGET" 'kubectl -n bookkaro get pods; echo; kubectl -n argocd get applications'
else
  echo "  skip  can't ssh to $SSH_TARGET (the site checks above are enough)"
fi

echo
if [ "$FAILED" = 0 ]; then
  echo "Ready for the demo."
else
  echo "Not ready: fix the FAIL lines (see docs/PRODUCTION_EXPLAINED.md, section 4)."
  exit 1
fi
