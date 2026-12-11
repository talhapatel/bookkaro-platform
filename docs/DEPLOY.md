# Deployment: the live server

How BookKaro runs on a free Oracle Cloud server at https://bookkaro-talha.duckdns.org

## 1. Laptop vs server

| | Laptop | Server |
|---|---|---|
| Runs on | Docker Compose | Kubernetes (k3s) |
| Images | built on your laptop | built by CI, downloaded from GHCR |
| Passwords | `.env` file | OpenBao (a safe for secrets) |
| Deploy | `docker compose up -d --build` | `git push`; Argo CD deploys |
| Address | http://localhost:3000 | https://bookkaro-talha.duckdns.org |
| Cost | free | free (Oracle Always Free) |

## 2. The words

| Word | Meaning |
|---|---|
| **Image** | a packaged app (Java + jar), ready to run |
| **Pod** | one running copy of an image |
| **Deployment** | "keep 1 pod of booking-service running"; replaces it if it dies |
| **Service** | a fixed name (`booking-service`) that finds the pods |
| **Ingress** | the door from the internet (Traefik), with HTTPS |
| **Namespace** | a folder for pods: `bookkaro`, `argocd`, `openbao` |
| **k3s** | a small, complete Kubernetes in one program |
| **Kustomize** | `base/` (same everywhere) + `production/` (server changes) |
| **Argo CD** | runs on the server and makes it match what Git says |
| **OpenBao** | stores passwords (open-source Vault) |
| **External Secrets** | copies passwords from OpenBao into Kubernetes |
| **cert-manager** | gets the free HTTPS certificate from Let's Encrypt |

## 3. The server in one picture

```mermaid
flowchart TB
  NET["Internet"] --> SL["Oracle Security List<br/>ports 80, 443 open"]
  subgraph VM["Oracle VM (ARM, 2 CPU, 12 GB) - k3s"]
    T["Traefik (Ingress)<br/>HTTPS"] --> GW["gateway"]
    GW --> APP["6 services + frontend"]
    APP --> DATA[("Postgres, Kafka, Redis")]
    ARGO["Argo CD"] -->|creates / updates| APP
    BAO["OpenBao"] --> ESO["External Secrets"] -->|Secret| APP
    CM["cert-manager"] -->|certificate| T
  end
  SL --> T
  GIT["GitHub repo"] -->|Argo CD reads every 2 min| ARGO
  GHCR["GHCR images"] -->|pods download| APP
```

## 4. The files

```
deploy/
├── kubernetes/
│   ├── base/
│   │   ├── apps/          one file per service: Deployment + Service
│   │   ├── data/          postgres, kafka, redis
│   │   └── config.yaml    shared settings (host names, ports)
│   └── production/
│       ├── kustomization.yaml   which image versions run (CI updates newTag)
│       ├── ingress.yaml         domain + HTTPS
│       └── secrets.yaml         "copy these secrets from OpenBao"
├── argocd/
│   ├── root.yaml          applied once by hand; installs everything in apps/
│   ├── apps/              cert-manager, external-secrets, openbao, platform, bookkaro
│   └── platform/          Let's Encrypt issuer, OpenBao connection, unseal job
└── server/
    ├── install.sh         one-time server setup
    ├── setup-openbao.sh   creates the secrets (called by install.sh)
    └── bao.sh             read or change a secret
```

## 5. How a password reaches the app

```mermaid
flowchart LR
  A["OpenBao<br/>secret/bookkaro/app<br/>DB_PASSWORD=..."] -->|External Secrets reads| B["Kubernetes Secret<br/>bookkaro-secrets"]
  B -->|envFrom| C["Pod environment<br/>DB_PASSWORD"]
  C -->|Spring reads| D["application.yml<br/>${DB_PASSWORD}"]
```

| OpenBao path | Kubernetes Secret | What's inside |
|---|---|---|
| `secret/bookkaro/app` | `bookkaro-secrets` | DB password, JWT key, admin password, `PUBLIC_URL`, payment keys |
| `secret/bookkaro/assistant` | `assistant-settings` | AI settings: `OPENAI_BASE_URL`, `OPENAI_API_KEY`, `OPENAI_MODELS` |

The Java code has no OpenBao code. It just reads environment variables.

**OpenBao is "sealed" after a restart** (it can't read its own data). The job in
`argocd/platform/openbao-unsealer.yaml` unseals it every 2 minutes. The key is in `~/.bookkaro/openbao-init.json`
on the server: **keep a copy somewhere safe**.

## 6. How a change goes live

```mermaid
flowchart LR
  P["git push"] --> CI["CI: test,<br/>build images"]
  CI --> R["GHCR"]
  CI --> C["CI commits new tag<br/>to kustomization.yaml"]
  C --> A["Argo CD sees it<br/>(within 2 min)"]
  A --> K["new pods start;<br/>old ones stop when new are ready"]
```

CI never logs in to the server. **Rollback:** `git revert` the `deploy: <sha>` commit and push.

## 7. Set up a new server (once)

**In the Oracle console:**

1. Create an Always Free ARM VM (Oracle Linux), 2 OCPU / 12 GB, and download its SSH key.
2. VM → Subnet → Security List → **Add Ingress Rule**: source `0.0.0.0/0`, TCP, ports `80,443`.
3. Optional: make the public IP **Reserved**, so it never changes.

**At duckdns.org:** point `bookkaro-talha` to the VM's public IP.

**On GitHub:** make the `bookkaro-*` packages public (profile → Packages → package → Settings → Change visibility).

**On the server:**

```bash
ssh -i ~/Downloads/ssh-key-*.key opc@<server-ip>
git clone https://github.com/talhapatel/bookkaro-platform.git
cd bookkaro-platform
bash deploy/server/install.sh      # asks for your Groq key; takes ~10 minutes
```

`install.sh` does: firewall → k3s → Argo CD → Argo CD installs the rest → OpenBao secrets.

Check:

```bash
kubectl -n argocd get applications   # all Synced / Healthy
kubectl -n bookkaro get pods         # all Running
kubectl -n bookkaro get certificate  # READY True
```

## 8. Everyday commands (on the server)

| Task | Command |
|---|---|
| See pods | `kubectl -n bookkaro get pods` |
| Logs of a service | `kubectl -n bookkaro logs deploy/booking-service -f` |
| Why won't a pod start? | `kubectl -n bookkaro describe pod <name>` (read Events at the bottom) |
| Restart everything | `kubectl -n bookkaro rollout restart deploy` |
| Read secrets | `bash deploy/server/bao.sh kv get secret/bookkaro/app` |
| Change a secret | `bash deploy/server/bao.sh kv patch secret/bookkaro/assistant OPENAI_MODELS=...` |
| Apply a secret change now | `kubectl -n bookkaro annotate externalsecret --all force-sync=$(date +%s) --overwrite` then restart |
| Ask Argo CD to check Git now | `kubectl -n argocd annotate application bookkaro argocd.argoproj.io/refresh=normal --overwrite` |

To type a secret without it showing on screen: `read -rsp "Key: " KEY; echo` then use `"$KEY"`.

**Admin pages** (not public). On your laptop: `ssh -L 8080:localhost:8080 opc@<server-ip>`, then on the server
`kubectl -n argocd port-forward svc/argocd-server 8080:80`, and open http://localhost:8080 (user `admin`, password:
`kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d`).

## 9. When the site is down

Check from the outside in:

| # | Check | How | Fix |
|---|---|---|---|
| 1 | VM running? | Oracle console → Instances | Start or Reboot |
| 2 | DNS right? | `dig +short bookkaro-talha.duckdns.org` = server IP | update DuckDNS |
| 3 | Can I SSH in? | `ssh opc@<ip>` | check Security List allows 22 |
| 4 | Kubernetes up? | `kubectl get nodes` → Ready | `sudo systemctl restart k3s` |
| 5 | Pods healthy? | `kubectl -n bookkaro get pods` | `describe pod`, `logs <pod> --previous` |
| 6 | Argo CD in sync? | `kubectl -n argocd get applications` | read the error, often a bad image tag |
| 7 | HTTPS? | `kubectl -n bookkaro get certificate` | `kubectl -n bookkaro describe challenge` |
| 8 | Disk / memory full? | `df -h /`, `free -h` | `sudo k3s crictl rmi --prune` |

`.github/workflows/uptime.yml` opens the site from GitHub every 30 minutes and emails you when it fails.

### Problems we really had

| Problem | Cause | Fix |
|---|---|---|
| Pods in a crash loop | Kubernetes added `REDIS_PORT=tcp://...` | `enableServiceLinks: false` |
| Server froze | 1 CPU / 6 GB was too small for 6 Java services | 2 CPU / 12 GB, longer startup probe |
| HTTPS never worked | Oracle Security List blocked 80/443 | add the ingress rule |
| AI stopped answering | provider error | switch model or provider in OpenBao |

## 10. What a big company would add

| Here | Real production |
|---|---|
| 1 server | many servers in 3 data centres |
| 1 copy of each service | 3+ copies, autoscaled |
| Postgres in a pod | managed database with a standby copy |
| no backups (demo data is re-created) | daily backups in another region, restores tested |
| OpenBao unseal key on the same server | cloud KMS auto-unseal |
| rolling update | canary: 5% of users first, auto-rollback |
| uptime check every 30 min | alerts that page an on-call engineer |
