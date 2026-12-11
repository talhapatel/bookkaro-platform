#!/usr/bin/env bash
# Configure OTLP export to Grafana Cloud.
#   bash deploy/k3s/grafana-cloud.sh <otlp-endpoint> <instance-id>   (prompts for the API token)
#   bash deploy/k3s/grafana-cloud.sh --off
# Endpoint and instance ID are on the stack's OpenTelemetry page; the token needs metrics:write and traces:write.
set -euo pipefail
export KUBECONFIG="${KUBECONFIG:-$HOME/.kube/config}"
cd "$(dirname "$0")/../.."
BAO="bash deploy/k3s/bao.sh"

restart() {
  kubectl -n bookkaro annotate externalsecret bookkaro-secrets force-sync="$(date +%s)" --overwrite >/dev/null
  sleep 5   # give External Secrets a moment to copy the new values into the Secret
  # one at a time to avoid starting all JVMs at once
  for s in identity catalog booking payment notification assistant; do
    kubectl -n bookkaro rollout restart "deploy/$s-service"
    kubectl -n bookkaro rollout status "deploy/$s-service" --timeout=10m
  done
}

if [ "${1:-}" = "--off" ]; then
  $BAO kv patch secret/bookkaro/app OTEL_EXPORT=false TRACING_SAMPLING=0.0 >/dev/null
  restart
  echo "Grafana Cloud export switched off."
  exit 0
fi

[ $# -eq 2 ] || { sed -n '2,13p' "$0"; exit 1; }
ENDPOINT="${1%/}"; INSTANCE="$2"
case "$ENDPOINT" in https://*/otlp) ;; *) echo "The endpoint should look like https://otlp-gateway-....grafana.net/otlp"; exit 1 ;; esac
read -rsp "Grafana Cloud API token (hidden): " TOKEN; echo
[ -n "$TOKEN" ] || { echo "No token given"; exit 1; }
AUTH="Basic $(printf '%s:%s' "$INSTANCE" "$TOKEN" | base64 -w0)"

# Validate credentials before changing anything (401/403 = wrong instance ID or token).
code=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "Authorization: $AUTH" \
  -H 'Content-Type: application/json' -d '{"resourceSpans":[]}' "$ENDPOINT/v1/traces" || true)
case "$code" in
  2*|400) echo "Grafana Cloud accepted the key." ;;
  *) echo "Grafana Cloud answered HTTP '$code' - check the endpoint, instance id and token."; exit 1 ;;
esac

$BAO kv patch secret/bookkaro/app \
  OTEL_EXPORT=true TRACING_SAMPLING=1.0 \
  MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT="$ENDPOINT/v1/traces" \
  OTEL_METRICS_ENDPOINT="$ENDPOINT/v1/metrics" \
  MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_HEADERS_AUTHORIZATION="$AUTH" \
  MANAGEMENT_OTLP_METRICS_EXPORT_HEADERS_AUTHORIZATION="$AUTH" >/dev/null
restart
echo "Done. In 5-10 minutes: Grafana Cloud -> Explore -> Tempo (traces) / Prometheus (metrics, e.g. http_server_requests)."
