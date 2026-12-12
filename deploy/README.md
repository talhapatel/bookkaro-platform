# Deploy

How BookKaro runs on the server. The full guide with diagrams is [docs/DEPLOY.md](../docs/DEPLOY.md).
(For running it on your laptop, see the main README.)

```
deploy/
├── ansible/             automated VM setup from your laptop
├── kubernetes/          the app, as Kubernetes YAML (Kustomize)
│   ├── base/            same in every environment
│   │   ├── apps/        6 services, gateway, frontend
│   │   ├── data/        postgres, kafka, redis
│   │   └── config.yaml  shared settings (hosts, ports)
│   └── production/      our Oracle server: image versions, HTTPS, secrets
├── argocd/              what Argo CD installs on the server
│   ├── root.yaml        applied during setup; Argo CD installs everything in apps/
│   ├── apps/            one file per Argo CD application
│   └── platform/        cluster setup: Let's Encrypt issuer, OpenBao secret store, unseal job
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

Follow [the Ansible guide](../docs/ANSIBLE.md) to set up a fresh VM, manage secrets or enable embeddings. Check the server over SSH.

```bash
kubectl -n bookkaro get pods
kubectl -n argocd get applications
```

Preview the Kubernetes manifests from a local checkout with `kubectl kustomize deploy/kubernetes/production`.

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
with metrics:write and traces:write. In [OpenBao](../docs/ANSIBLE.md#manage-secrets), edit `secret/bookkaro/app` and preserve the other values.

| Field | Value |
|---|---|
| `OTEL_EXPORT` | `true` |
| `TRACING_SAMPLING` | `1.0` |
| `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT` | OTLP endpoint followed by `/v1/traces` |
| `OTEL_METRICS_ENDPOINT` | OTLP endpoint followed by `/v1/metrics` |
| `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_HEADERS_AUTHORIZATION` and `MANAGEMENT_OTLP_METRICS_EXPORT_HEADERS_AUTHORIZATION` | `Basic ` followed by the Base64 encoding of `instanceID:token` |

Sync and restart as described in the guide. To disable export, set `OTEL_EXPORT` to `false` and `TRACING_SAMPLING` to `0.0`, then sync and restart again.
