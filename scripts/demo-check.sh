#!/usr/bin/env bash
# shellcheck disable=SC2015   # "check && ok || bad" is safe here: ok() always succeeds
# Pre-flight check before a live demo (run it on your Mac 30 minutes before, and again 2 minutes before).
#   scripts/demo-check.sh                       checks https://bookkaro-talha.duckdns.org
#   scripts/demo-check.sh https://other.site    another address
# If "ssh bookkaro" works (the shortcut from the handbook), it also shows the pods and Argo CD's view.
set -uo pipefail
SITE="${1:-https://bookkaro-talha.duckdns.org}"
SSH_TARGET="${SSH_TARGET:-bookkaro}"
ok()   { printf '  \033[32mOK\033[0m   %s\n' "$*"; }
bad()  { printf '  \033[31mFAIL\033[0m %s\n' "$*"; FAILED=1; }
FAILED=0

echo "== The live site: $SITE"
code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 15 "$SITE/gateway/health"); [ "$code" = 200 ] && ok "gateway answers" || bad "gateway: HTTP $code"
cities=$(curl -s --max-time 15 "$SITE/api/v1/cities" | python3 -c "import json,sys; print(', '.join(c['name'] for c in json.load(sys.stdin)))" 2>/dev/null)
[ -n "$cities" ] && ok "catalog + database: $cities" || bad "no cities from the catalog API"
version=$(curl -s --max-time 15 "$SITE/version.json")
[ -n "$version" ] && ok "live version: $version" || bad "no /version.json"
days=$(echo | openssl s_client -servername "${SITE#https://}" -connect "${SITE#https://}:443" 2>/dev/null | openssl x509 -noout -enddate 2>/dev/null | cut -d= -f2)
[ -n "$days" ] && ok "HTTPS certificate valid until $days" || bad "could not read the HTTPS certificate"

echo "== Git on this Mac"
git fetch -q origin main 2>/dev/null
behind=$(git rev-list --count HEAD..origin/main 2>/dev/null || echo "?"); ahead=$(git rev-list --count origin/main..HEAD 2>/dev/null || echo "?")
[ "$behind" = 0 ] && ok "up to date with GitHub" || bad "$behind commit(s) behind GitHub: run git pull"
[ "$ahead" = 0 ] && ok "nothing unpushed" || echo "  note $ahead commit(s) not pushed yet"
[ -z "$(git status --porcelain)" ] && ok "working tree clean" || echo "  note uncommitted changes: $(git status --porcelain | wc -l | tr -d ' ') file(s)"

echo "== The server (via ssh $SSH_TARGET)"
if ssh -o BatchMode=yes -o ConnectTimeout=5 "$SSH_TARGET" true 2>/dev/null; then
  ssh "$SSH_TARGET" 'kubectl -n bookkaro get pods --no-headers | awk "{print \"  \" \$1, \$2, \$3}"; echo; kubectl -n argocd get applications'
else
  echo "  skip  ssh $SSH_TARGET does not work from here (fine: the site checks above are what matter)"
fi

echo
[ "$FAILED" = 0 ] && echo "READY FOR THE DEMO" || { echo "NOT READY - fix the FAIL lines (runbook: docs/PRODUCTION_EXPLAINED.md, section 4)"; exit 1; }
