#!/usr/bin/env bash
# CI helper: which of the 8 images must be built (and deployed) for this commit?
#
# An image is rebuilt only when ITS files changed:
#   <x>-service   backend/services/<x>-service + the shared backend code (common, contracts, pom.xml, Dockerfile)
#   frontend      frontend/
#   gateway       backend/services/gateway-service (Spring Cloud Gateway) + the backend build files
#   (a change to .github/workflows/ci.yml rebuilds everything, to be safe)
#
# "Changed since when?"
#   push to main   since the commit that image was LAST DEPLOYED from (its newTag in k8s/overlays/oracle).
#                  So a pipeline that was cancelled by a newer push loses nothing: its changes are picked up next time.
#   pull request   since the PR's base commit
#   run by hand    everything
#
# Writes GitHub Actions outputs: images (JSON list), services (JSON list), frontend (true/false), e2e (true/false).
# Try it locally:  EVENT=push bash scripts/ci-changes.sh
set -euo pipefail

ALL=(identity-service catalog-service booking-service payment-service notification-service assistant-service frontend gateway)
KUSTOMIZATION=k8s/overlays/oracle/kustomization.yaml
EVENT="${EVENT:-push}"
OUT="${GITHUB_OUTPUT:-/dev/stdout}"
SUMMARY="${GITHUB_STEP_SUMMARY:-/dev/null}"

paths_for() {
  case "$1" in
    frontend) echo "frontend .github/workflows/ci.yml" ;;
    gateway)  echo "backend/services/gateway-service backend/pom.xml backend/Dockerfile backend/.mvn backend/mvnw .github/workflows/ci.yml" ;;
    *)        echo "backend/services/$1 backend/common backend/contracts backend/pom.xml backend/Dockerfile backend/.mvn backend/mvnw .github/workflows/ci.yml" ;;
  esac
}

deployed_tag() {   # the newTag under "- name: bookkaro-<image>"
  awk -v n="bookkaro-$1" '$0 ~ ("name: " n "$") {f=1} f && /newTag:/ {print $2; exit}' "$KUSTOMIZATION"
}

base_for() {
  case "$EVENT" in
    pull_request) echo "${PR_BASE:-}" ;;
    push)         deployed_tag "$1" ;;
    *)            echo "" ;;            # workflow_dispatch: no base = build everything
  esac
}

changed=()
for image in "${ALL[@]}"; do
  base="$(base_for "$image")"
  # shellcheck disable=SC2046   # the paths are meant to split into separate arguments
  if [ -n "$base" ] && git cat-file -e "${base}^{commit}" 2>/dev/null \
     && git diff --quiet "$base" HEAD -- $(paths_for "$image"); then
    echo "unchanged  $image  (same as $base)"
  else
    echo "BUILD      $image  (base: ${base:-none})"
    changed+=("$image")
  fi
done

json() { if [ "$#" -eq 0 ]; then echo '[]'; else printf '%s\n' "$@" | jq -R . | jq -sc .; fi; }

services=()
frontend=false
for image in "${changed[@]+"${changed[@]}"}"; do
  case "$image" in
    *-service) services+=("$image") ;;
    gateway)   services+=("gateway-service") ;;   # the gateway is a Java module too: run its tests
    frontend)  frontend=true ;;
  esac
done

# The end-to-end test runs when a backend service or the gateway changed (a frontend-only change is covered by the
# frontend job's own tests), or when only the compose file or test scripts changed.
e2e=false
if [ "${#services[@]}" -gt 0 ]; then
  e2e=true
else
  since="${PR_BASE:-${BEFORE:-}}"
  if [ -z "$since" ] || ! git cat-file -e "${since}^{commit}" 2>/dev/null \
     || ! git diff --quiet "$since" HEAD -- docker-compose.yml scripts infra .env.example; then
    e2e=true
  fi
fi

{
  echo "images=$(json "${changed[@]+"${changed[@]}"}")"
  echo "services=$(json "${services[@]+"${services[@]}"}")"
  echo "frontend=$frontend"
  echo "e2e=$e2e"
} >> "$OUT"

{
  echo "### What this commit rebuilds"
  if [ "${#changed[@]}" -eq 0 ]; then echo "Nothing: no image's files changed."; else printf -- '- %s\n' "${changed[@]}"; fi
} >> "$SUMMARY"
