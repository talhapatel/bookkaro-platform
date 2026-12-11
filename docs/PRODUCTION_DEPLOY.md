# Production-style deployment: Kubernetes + GitOps + Vault, still free

> New to this? Read [FILES_EXPLAINED.md](FILES_EXPLAINED.md) first, then follow the step-by-step
> `docs/bookkaro-deploy-handbook.html`.

On your laptop, Docker Compose and a `.env` file are the right way to start (`docker compose up -d --build`). That is not how companies
run services, though. The public demo on the free Oracle VM uses the setup you meet at work:

| | Laptop (Docker Compose) | Public server (this guide) |
|---|---|---|
| Runs on | Docker Compose | **Kubernetes** (k3s, a certified lightweight distribution) |
| Service discovery | Docker DNS | **Kubernetes Services + CoreDNS**, traffic only to *ready* pods |
| Images | built on the server | built once by **CI**, pulled from **GHCR**, pinned to a **commit SHA** |
| Secrets | `.env` file on the server | **OpenBao** (open-source Vault) → **External Secrets Operator** → Kubernetes Secrets |
| Deploying | SSH in, run a script | **GitOps**: push to `main`, **Argo CD** deploys; rollback = `git revert` |
| Way in | localhost:3000 | **Traefik Ingress** (+ Cloudflare tunnel, or Let's Encrypt with cert-manager) |
| Health | Compose health checks | startup / liveness / readiness probes, rolling updates with zero downtime, HPA |
| Backups | none | nightly `pg_dumpall` CronJob, 7 days kept |
| Cost | £0 | **£0** (all open source, Oracle Always Free) |

Everything below is in the repo: `deploy/kubernetes/production/`, `deploy/argocd/`, `deploy/server/`, and the `gitops` job in
`.github/workflows/ci.yml`.

---

## 1. The picture

```
                 ┌──────────────────────────── GitHub ─────────────────────────────┐
   git push ───► │ CI: test ─► build images (amd64+arm64) ─► push ghcr.io/...:<sha>│
                 │      └─► commit "deploy: oracle -> <sha>" in deploy/kubernetes/production │
                 └───────────────────────────────▲─────────────────────────────────┘
                                                 │ Argo CD polls git every 2 min (pull, not push:
                                                 │ CI never gets a key to the server)
 ┌──────────────────────── Oracle VM: k3s (one node) ───────────────────────────────────────────────┐
 │  argocd ns:   Argo CD ── applies ──► everything below, keeps it equal to git (self-heal)            │
 │                                                                                                    │
 │  openbao ns:  OpenBao (secrets, encrypted on disk) ◄── reads ── external-secrets ns: ESO           │
 │                                                                     │ writes Kubernetes Secrets    │
 │  bookkaro ns:                                                       ▼                              │
 │   Internet ─► Traefik (Ingress, :80/:443) ─┐       bookkaro-secrets, assistant-settings            │
 │   Cloudflare ─► cloudflared (HTTPS tunnel) ─┴─► gateway (SCG) ─► identity · catalog · booking ·   │
 │                                                                   payment · notification · assistant│
 │                                                    Postgres · Kafka · Redis · Grafana LGTM · backups│
 └────────────────────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Service discovery, the Kubernetes way

Every service has a **Service** object next to its Deployment (`deploy/kubernetes/base/apps/*.yaml`):

```yaml
kind: Service
metadata: { name: booking-service }
spec:
  selector: { app.kubernetes.io/name: booking-service }   # "all pods with this label"
  ports: [{ port: 8083, targetPort: http }]
```

What that gives you, with no extra software:

1. **A stable name.** CoreDNS answers `booking-service` (same namespace) or
   `booking-service.bookkaro.svc.cluster.local` (anywhere) with one virtual IP that never changes.
2. **A live list of endpoints.** Kubernetes keeps an EndpointSlice with the IPs of the matching pods **that pass
   their readiness probe**. A pod that is starting, overloaded or shutting down is removed from the list
   automatically, so nobody calls it.
3. **Load balancing.** kube-proxy spreads connections over the ready pods. When the HPA scales booking-service to
   3 pods, callers don't change anything.

So the services are configured with plain names (`BOOKING_SERVICE_URL: http://booking-service:8083` in
`deploy/kubernetes/base/config.yaml`), and so does the gateway's routing table (Spring Cloud Gateway,
`backend/services/gateway-service/src/main/resources/application.yml`).

See it on the server:

```bash
kubectl -n bookkaro get svc                                  # names + virtual IPs
kubectl -n bookkaro get endpointslices -l kubernetes.io/service-name=booking-service   # the READY pod IPs
kubectl -n bookkaro run dns --rm -it --image=busybox:1.36 --restart=Never -- nslookup booking-service
kubectl -n bookkaro scale deploy/catalog-service --replicas=2 && kubectl -n bookkaro get endpointslices -w
```

**Why not Eureka / Consul?** They solve the same problem *inside the application* (a registry the services call).
On Kubernetes the platform already does it, for every language, with health built in. One less server to run, no
client library, no code. (Full reasoning: [MICROSERVICES.md](MICROSERVICES.md#3-service-discovery-why-no-eureka).)

---

## 3. Secrets and arguments from OpenBao

**OpenBao** is the open-source fork of HashiCorp Vault (Linux Foundation, MPL licence): same API, a `bao` CLI that
works like `vault`. Free, runs in the cluster.

### What lives where

| Kind of value | Where | Why |
|---|---|---|
| Secrets: DB password, JWT key, admin password, payment keys | OpenBao `secret/bookkaro/app` | encrypted, access-controlled, versioned, audited, never in git |
| Environment arguments: `PUBLIC_URL`, AI provider, model, Groq key | OpenBao `secret/bookkaro/app` / `secret/bookkaro/assistant` | different per environment, change without a commit |
| Shared, non-secret config: hostnames, Kafka address, cache type | git, `deploy/kubernetes/base/config.yaml` (ConfigMap) | reviewed in pull requests, same everywhere |

### How a secret reaches a service

```
OpenBao  secret/bookkaro/app
   ▲  1. ESO logs in with ITS OWN Kubernetes service-account token ("Kubernetes auth")
   │     OpenBao checks the token with the Kubernetes API, then grants policy bookkaro-read (read-only)
   │  2. ESO reads the keys
External Secrets Operator ──3. writes──► Secret bookkaro-secrets (namespace bookkaro)
                                              │ 4. envFrom: secretRef
                                              ▼
                                         every service's environment (JWT_SECRET, DB_PASSWORD, ...)
```

- `deploy/argocd/platform/secret-store.yaml`: the **ClusterSecretStore**, i.e. how ESO reaches and logs in to OpenBao.
- `deploy/kubernetes/production/secrets.yaml`: the two **ExternalSecrets**: "make Secret X from OpenBao path Y".
- `deploy/server/setup-openbao.sh`: creates the engine, the **policy** (read `secret/bookkaro/*`, nothing else), the
  **role** (only service account `external-secrets/external-secrets` may use it) and the first random values.
- The Spring services have **no Vault code** and did not change. That is the point of ESO: apps keep reading
  environment variables, the platform decides where they come from.

### Sealed and unsealed

OpenBao encrypts everything it stores. When it starts it is **sealed**: it has the data but not the key to read it.
`setup-openbao.sh` creates that key once (`~/.bookkaro/openbao-init.json`, mode 600, **back it up**) and unseals.
After a restart, `deploy/argocd/platform/openbao-unsealer.yaml` (a CronJob, every 2 minutes) unseals it again.

While OpenBao is sealed the **app keeps running**: the Kubernetes Secrets ESO already wrote are still there. Only
new changes wait.

### Day-to-day

```bash
bash deploy/server/bao.sh kv get secret/bookkaro/app                        # read (as admin)
bash deploy/server/bao.sh kv patch secret/bookkaro/assistant OPENAI_CHAT_MODEL=openai/gpt-oss-120b
bash deploy/server/bao.sh kv metadata get secret/bookkaro/app               # every version is kept
bash deploy/server/bao.sh kv rollback -version=1 secret/bookkaro/app        # undo a change
kubectl -n bookkaro annotate externalsecret bookkaro-secrets force-sync=$(date +%s) --overwrite   # copy now
kubectl -n bookkaro rollout restart deploy                               # pods read env vars at start
```

Rotating the Groq key you once pasted somewhere public: create a new key at console.groq.com, run the `kv patch`
above with `OPENAI_API_KEY=...`, force-sync, restart `assistant-service`, delete the old key at Groq.

> Do not change `DB_PASSWORD` this way: Postgres stores the password it was created with. Change it in Postgres
> first (`ALTER USER bookkaro PASSWORD '...'`), then in OpenBao.

---

## 4. GitOps with Argo CD

**Push, not pull** is how most CI/CD starts: the pipeline SSHes into the server and runs commands. GitOps turns it
around: an agent **inside** the cluster pulls the desired state from git and applies it.

| | CI pushes to the server | GitOps (Argo CD) |
|---|---|---|
| Server credentials in CI | yes (SSH key, kubeconfig) | **none** |
| What's running? | look at the server | **look at git** |
| Someone edits the cluster by hand | stays changed | **reverted** within minutes (self-heal) |
| Rollback | re-run an old pipeline | **`git revert`** |

### The flow, from a commit to running pods

1. You push to `main`. CI runs the tests (backend, frontend, k8s manifests, end-to-end).
2. Job `images` builds the 8 images for **amd64 and arm64** (the Oracle server is ARM) and pushes
   `ghcr.io/talhapatel/bookkaro-<name>:<sha>`. The Dockerfiles compile on the build machine's CPU
   (`FROM --platform=$BUILDPLATFORM`) so the ARM build only repeats the small runtime layer.
3. Job `gitops` rewrites the 8 `newTag:` lines in `deploy/kubernetes/production/kustomization.yaml` to `<sha>` and commits
   `deploy: oracle -> <sha> [skip ci]`.
4. Argo CD sees the commit (within 2 minutes), renders the overlay with Kustomize and applies the difference.
   Deployments roll pod by pod (`maxUnavailable: 0`): a new pod gets traffic only when its readiness probe passes.

### App of apps and sync waves

`deploy/argocd/root.yaml` is the only thing applied by hand (by `install.sh`). It points at `deploy/argocd/apps/`, one file per
Argo CD Application, installed in order:

| Wave | App | Source |
|---|---|---|
| -3 | `external-secrets` | Helm chart `external-secrets` 2.10.0 |
| -3 | `openbao` | Helm chart `openbao` 0.26.0 |
| -2 | `platform` | `deploy/argocd/platform/` (secret store, unsealer) |
| 0 | `bookkaro` | `deploy/kubernetes/production/` |

To add a component, add a file to `deploy/argocd/apps/` and push. To upgrade a chart, change its `targetRevision` and push.

One detail worth knowing for interviews: booking and catalog have a **HorizontalPodAutoscaler**, which changes
`spec.replicas`. Git says `replicas: 1`, so a naive self-heal would fight the autoscaler forever.
`deploy/argocd/apps/bookkaro.yaml` tells Argo CD to ignore that field.

---

## 5. Move the server over (about 20 minutes)

### Before: on GitHub

1. Push this code to `main` and wait for CI to finish. Check the Actions run: job **gitops** committed
   `deploy: oracle -> <sha>`.
2. Make the 8 images public so the server can pull them without a password: GitHub → your profile → **Packages** →
   each `bookkaro-*` → **Package settings** → **Change visibility** → Public.
   (Private works too: put a GHCR token in OpenBao and add an `imagePullSecret`. Public is simpler for a demo.)
3. Forked the repo under another name? Replace `talhapatel` in `deploy/argocd/**/*.yaml` and
   `deploy/kubernetes/production/kustomization.yaml`.

### On the server

```bash
ssh opc@<server-ip>
cd ~/bookkaro-platform && git pull
bash deploy/server/install.sh
```

It stops the Compose version, installs k3s, Helm and Argo CD, hands over to git, initialises OpenBao (asks for your
Groq key if the old `.env` has none) and prints the links. The first start pulls images and starts six JVMs: give it
up to 10 minutes. Watch it:

```bash
kubectl get applications -n argocd          # root, external-secrets, openbao, platform, bookkaro: Synced / Healthy
kubectl -n bookkaro get pods -w
free -h                                      # whole stack: roughly 7-8 GB
```

The app answers on **https://bookkaro-talha.duckdns.org** (and on the Cloudflare tunnel address the script printed,
as a backup). For the domain, Oracle's **Security List** must allow ports 80 and 443: Oracle console → your VM → Subnet → Security List → Add
Ingress Rule → source `0.0.0.0/0`, TCP, port `80,443`.

### Open the dashboards (nothing admin-related is exposed to the internet)

```bash
# on your laptop
ssh -L 8080:localhost:8080 -L 8200:localhost:8200 -L 3001:localhost:3001 opc@<server-ip>
# then, in that SSH session
kubectl -n argocd port-forward svc/argocd-server 8080:80 &
kubectl -n openbao port-forward svc/openbao 8200:8200 &
```

Argo CD on http://localhost:8080, OpenBao on http://localhost:8200, Grafana on http://localhost:3001.

### HTTPS on the free domain (set up)

The demo answers on **https://bookkaro-talha.duckdns.org** with a free Let's Encrypt certificate:

1. **DuckDNS** (duckdns.org, sign in with GitHub or Google) points `bookkaro-talha` at the server's public IP.
2. Oracle's **Security List** allows TCP 80 and 443 (step above).
3. `deploy/argocd/apps/cert-manager.yaml` installs cert-manager; `deploy/argocd/platform/cluster-issuer.yaml` says
   "use Let's Encrypt, prove ownership over HTTP through Traefik".
4. `deploy/kubernetes/production/ingress.yaml` (enabled in `deploy/kubernetes/production`) puts the host name, the TLS section and an
   http→https redirect on the Ingress. cert-manager sees the annotation, gets the certificate and renews it every ~60 days.
5. Once: `bash deploy/server/bao.sh kv patch secret/bookkaro/app PUBLIC_URL=https://bookkaro-talha.duckdns.org`
   then `kubectl -n bookkaro rollout restart deploy/payment-service`.

Check it: `kubectl -n bookkaro get certificate` (READY True) · stuck? `kubectl -n bookkaro describe challenge`.
Another domain: change the name in `deploy/kubernetes/production/ingress.yaml` (3 places), commit, push, update DuckDNS.

### Starting from scratch

```bash
/usr/local/bin/k3s-uninstall.sh     # removes the cluster AND its data (OpenBao too); ~/.bookkaro stays
bash deploy/server/install.sh        # a fresh install
```

---

## 6. Day-2 operations

| Task | Command |
|---|---|
| What's deployed? | `kubectl get applications -n argocd` · Argo CD UI · `git log deploy/kubernetes/production` |
| Roll back a release | `git revert <the "deploy: oracle -> sha" commit> && git push` |
| Logs of one service | `kubectl -n bookkaro logs deploy/booking-service -f` |
| Why is a pod not starting? | `kubectl -n bookkaro describe pod <name>` (Events at the bottom) |
| Restart everything | `kubectl -n bookkaro rollout restart deploy` |
| Memory per pod | `kubectl top pods -A` |
| Backups | `kubectl -n bookkaro get cronjob,jobs` · `kubectl -n bookkaro create job --from=cronjob/postgres-backup now` |
| Change a secret | section 3, "Day-to-day" |
| Pause GitOps (debugging) | Argo CD UI → app → disable auto-sync. Turn it back on afterwards! |

---

## 7. What is still not production (be honest in interviews)

| Here | A company would |
|---|---|
| One node: if the VM stops, everything stops | 3+ nodes across availability zones, PodDisruptionBudgets |
| OpenBao unseal key in a Kubernetes Secret on the same node | auto-unseal with a cloud KMS (OCI / AWS / GCP KMS), or key shares held by several people |
| OpenBao root token in a file | revoke it after setup; admins log in with SSO (OIDC); audit log shipped off the server |
| Plain HTTP inside the cluster | TLS for OpenBao; mTLS between services (service mesh) |
| No NetworkPolicies | default-deny, then allow gateway → services → databases only |
| Postgres, Kafka in pods; backups on the same disk | managed database and Kafka; backups copied to object storage, restores tested |
| Argo CD admin password | SSO, RBAC per team, one Argo CD project per team |
| Quick tunnel URL changes on restart | own domain, load balancer, WAF |

---

## 8. Interview answer

*"The demo runs on a free Oracle ARM VM with k3s. CI tests everything, builds multi-arch images to GHCR tagged with
the commit SHA, and commits that SHA to the deployment overlay. Argo CD on the cluster pulls from git, so CI holds no
server credentials and rollback is a git revert. Services find each other through Kubernetes Services and DNS, and
only ready pods get traffic. Secrets live in OpenBao, the open-source Vault; External Secrets Operator logs in with
Kubernetes auth and a read-only policy and turns them into Kubernetes Secrets, so the Spring services needed no
code change. What I'd add for real production: more nodes, KMS auto-unseal, NetworkPolicies, a managed database."*
