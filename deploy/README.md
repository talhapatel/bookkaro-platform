# Deploy

How BookKaro runs on the server. (For running it on your laptop, see `docker-compose.yml` in the repo root.)

```
deploy/
├── kubernetes/          the app, as Kubernetes YAML (Kustomize)
│   ├── base/            same in every environment
│   │   ├── apps/        6 services, gateway, frontend
│   │   ├── data/        postgres, kafka, redis
│   │   └── config.yaml  shared settings (hosts, ports)
│   └── production/      our Oracle server: image versions, HTTPS, secrets, backup
├── argocd/              what Argo CD installs on the server
│   ├── root.yaml        applied once by hand; Argo CD installs everything in apps/
│   ├── apps/            one file per Argo CD application
│   └── platform/        cluster setup: Let's Encrypt issuer, OpenBao secret store, unseal job
├── server/              scripts you run on the server
│   ├── install.sh       one-time setup: k3s, Argo CD, OpenBao
│   ├── setup-openbao.sh called by install.sh
│   ├── bao.sh           read or change a secret
│   ├── dashboards.sh    open the Argo CD and OpenBao UIs
│   └── grafana-cloud.sh send metrics and traces to Grafana Cloud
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
