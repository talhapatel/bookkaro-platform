# Deploy

How BookKaro runs on the server. The full guide with diagrams is [docs/DEPLOY.md](../docs/DEPLOY.md).
(For running it on your laptop, see the main README.)

```
deploy/
├── kubernetes/          the app, as Kubernetes YAML (Kustomize)
│   ├── base/            same in every environment
│   │   ├── apps/        6 services, gateway, frontend
│   │   ├── data/        postgres, kafka, redis
│   │   └── config.yaml  shared settings (hosts, ports)
│   └── production/      our Oracle server: image versions, HTTPS, secrets
├── argocd/              what Argo CD installs on the server
│   ├── root.yaml        applied once by hand; Argo CD installs everything in apps/
│   ├── apps/            one file per Argo CD application
│   └── platform/        cluster setup: Let's Encrypt issuer, OpenBao secret store, unseal job
├── server/              scripts you run on the server
│   ├── install.sh       one-time setup: k3s, Argo CD, OpenBao
│   ├── setup-openbao.sh called by install.sh
│   └── bao.sh           read or change a secret
└── docker/              local Postgres init script (used by docker-compose.yml)
```

## How a change goes live

1. You push to `main`.
2. CI tests the code, builds the changed images and pushes them to GHCR.
3. CI updates `newTag` in `kubernetes/production/kustomization.yaml` and commits it.
4. Argo CD on the server sees the commit and rolls out the new version (within about 2 minutes).

CI never logs in to the server. To roll back, revert the `deploy:` commit.

## Argo CD applications

Installed in this order (sync waves):

| App | What it installs | From |
|---|---|---|
| cert-manager | HTTPS certificates | Helm chart |
| external-secrets | copies secrets from OpenBao into Kubernetes | Helm chart |
| openbao | the secret store | Helm chart |
| platform | Let's Encrypt issuer, secret store connection, unseal job | `argocd/platform/` |
| bookkaro | the app | `kubernetes/production/` |

## Common tasks

Run these on the server, from the repo folder.

```bash
# set up a new server
bash deploy/server/install.sh

# see what's running
kubectl -n bookkaro get pods
kubectl -n argocd get applications

# change a secret, then restart
bash deploy/server/bao.sh kv patch secret/bookkaro/app KEY=value
kubectl -n bookkaro rollout restart deploy

# check what Argo CD will apply
kubectl kustomize deploy/kubernetes/production
```

## Admin UIs (not public)

```bash
# on your laptop: forward the ports over SSH
ssh -L 8080:localhost:8080 -L 8200:localhost:8200 opc@<server-ip>

# on the server
kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d; echo
kubectl -n argocd port-forward svc/argocd-server 8080:80 &
kubectl -n openbao port-forward svc/openbao 8200:8200 &
```

Argo CD: http://localhost:8080 (user `admin`). OpenBao: http://localhost:8200 (root token in `~/.bookkaro/openbao-init.json`).

## Monitoring (optional, Grafana Cloud)

Create a free Grafana Cloud stack, open its OpenTelemetry page and note the OTLP endpoint, instance ID and a token
with metrics:write and traces:write. Then on the server:

```bash
read -rp "OTLP endpoint (ends in /otlp): " ENDPOINT
read -rp "Instance ID: " INSTANCE
read -rsp "Token: " TOKEN; echo
AUTH="Basic $(printf '%s:%s' "$INSTANCE" "$TOKEN" | base64 -w0)"
bash deploy/server/bao.sh kv patch secret/bookkaro/app OTEL_EXPORT=true TRACING_SAMPLING=1.0 \
  MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT="$ENDPOINT/v1/traces" \
  OTEL_METRICS_ENDPOINT="$ENDPOINT/v1/metrics" \
  MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_HEADERS_AUTHORIZATION="$AUTH" \
  MANAGEMENT_OTLP_METRICS_EXPORT_HEADERS_AUTHORIZATION="$AUTH"
kubectl -n bookkaro annotate externalsecret bookkaro-secrets force-sync=$(date +%s) --overwrite
kubectl -n bookkaro rollout restart deploy
```

To turn it off: `bash deploy/server/bao.sh kv patch secret/bookkaro/app OTEL_EXPORT=false TRACING_SAMPLING=0.0`, then restart.
