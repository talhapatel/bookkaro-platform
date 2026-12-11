# How a real production app works (and how BookKaro compares)

> Read after [ARCHITECTURE.md](ARCHITECTURE.md) (our own HLD). This page answers three questions:
> **1.** Is our HLD right? **2.** How would a company like BookMyShow run this for millions of people?
> **3.** What did we copy from real production onto our one free server, and what do you do when the site is down?

## 1. Our HLD, checked against the code

![BookKaro HLD](images/hld.svg)

Every box was checked against the real config:

| Box | Where it lives | Correct? |
|---|---|---|
| DuckDNS → server IP | DuckDNS website | ✅ |
| Ingress (Traefik) with HTTPS | `deploy/kubernetes/production/ingress.yaml` → Service `gateway`; certificate from `deploy/kubernetes/production/ingress.yaml` | ✅ ingress **before** the gateway |
| API gateway (Spring Cloud Gateway) | `gateway-service/application.yml`: `/api/v1/auth` → identity, `/api/v1/bookings` → booking, ... `/` → frontend, `/internal/` blocked; JWT check + Redis rate limit | ✅ |
| 6 services + frontend | `deploy/kubernetes/base/apps`, `deploy/kubernetes/base/apps` | ✅ |
| Own database each, Kafka, Redis | `deploy/kubernetes/base/data` | ✅ |
| Services also **call each other** | `backend/contracts/*Client.java` → `/internal/...` endpoints (e.g. payment asks booking the price) | ✅ added to the picture ("ask = HTTP /internal") |
| Nightly backup | `deploy/kubernetes/production/backup.yaml` | ✅ added to the picture |
| Argo CD, OpenBao + External Secrets, cert-manager | `deploy/argocd/` | ✅ not in the request path |
| Monitoring | Grafana Cloud, **outside** the VM (`deploy/server/grafana-cloud.sh`) | ✅ survives the server |

So yes: **browser → DNS → ingress → API gateway → microservice → its own DB (+ Kafka, Redis)** is right.

## 2. The same app at real-company scale

![How a real production app is built](images/prod-hld.svg)

Read it top to bottom, like one click:

1. **DNS** (Route 53, Cloudflare) answers with the **nearest healthy region**, not one fixed IP.
2. **CDN + WAF.** The React files and posters come from a CDN server in your city, so they never touch our
   servers. The **WAF** (web application firewall) blocks attacks and bots; the **DDoS shield** absorbs floods.
   On a big ticket drop (a superstar's first-day show) a **waiting room** lets people in a few thousand at a time.
3. **Load balancer** (managed by the cloud). It spreads traffic over **3 availability zones**, which are 3 separate
   data centres in one city. If one zone burns down, the other two keep serving.
4. **Ingress + API gateway.** The same two jobs as ours (HTTPS, route `/api/v1/...`). Usually it also checks the
   JWT and rate-limits each user, so bad requests stop at the door.
5. **Microservices on managed Kubernetes** (EKS/GKE/AKS). Each service runs **many copies (pods) spread over the
   zones**. The **autoscaler (HPA)** adds pods when CPU goes up and the cluster adds servers. A **rolling update**
   swaps pods one by one, so a deploy never takes the site down.
6. **Data is copied.** Each service's Postgres has a **primary + standby in another zone** (automatic failover in
   ~30 s) and **read replicas** for the heavy "browse movies" traffic. Kafka keeps every message on **3 brokers**.
   Redis is a cluster. Search runs on OpenSearch; files go to object storage (S3).
7. **Keeps it running.** CI/CD with **canary** releases (5% of users get the new version first; bad numbers → automatic
   rollback), secrets in **Vault/KMS**, **metrics, logs and traces**, and **alerts that page the on-call engineer**.
8. **Disaster recovery.** Backups and database copies live in a **second region**. Two numbers are agreed in advance:
   **RPO** (how much data may we lose? e.g. 5 minutes) and **RTO** (how fast must we be back? e.g. 1 hour).

And the promise that ties it together is an **SLO**, e.g. "99.95% of requests succeed this month" (that allows
about 22 minutes of failure a month). Teams watch the **error budget**: if it is used up, they stop shipping
features and fix reliability.

### BookKaro vs real production, side by side

| Concern | BookKaro (free, 1 server) | Real production | Why it matters |
|---|---|---|---|
| Servers | 1 VM | dozens to thousands, 3 zones | one machine dying = site down |
| DNS | DuckDNS, 1 IP | geo DNS + health checks | send users to a working region |
| Static files | served by our frontend pod | CDN | fast everywhere, no load on servers |
| Attacks | gateway rate limit (Redis) + JWT check at the edge | WAF + DDoS shield + bot rules | stop abuse before it costs money |
| Entry | Traefik ingress | cloud load balancer + ingress | survive a zone failure |
| Service copies | 1 each (gateway 2) | 3–50 each, autoscaled | no single point of failure, handle peaks |
| Deploy | Argo CD, rolling update, **only changed services** | Argo CD/Spinnaker + **canary** + auto-rollback | bad version hits few users |
| Database | 1 Postgres, 6 databases | managed Postgres per service, standby + replicas | no data loss, fast failover |
| Kafka / Redis | 1 broker / 1 node | 3+ brokers, Redis cluster | a broker can die safely |
| Secrets | OpenBao + External Secrets | Vault / cloud KMS + rotation | same idea ✅ |
| Observability | **Grafana Cloud** (free), outside the VM | separate monitoring stack + alerts + on-call | see problems even when the app is down |
| Startup time | plain `java -jar` (10-minute startup probe) | CDS/AOT cache or GraalVM native images | fast scale-up and fast recovery |
| Uptime check | **GitHub Actions every 30 min** (new) | probes from many countries every minute | know before customers tell you |
| Backups | nightly dump on the VM, **+ Object Storage** (new) | point-in-time recovery, other region, tested restores | backups on the same disk die with it |
| Disaster recovery | rebuild from git + backup | second region, RPO/RTO targets | survive losing a whole region |

The **design** is already production-shaped (ingress, gateway, service per business area, database per service,
events, GitOps, secrets manager). Real production mostly adds **more copies** and **more safety nets**.

### Interview one-liners

- *"How do you make it highly available?"* Run at least 2–3 copies of everything across zones behind a load
  balancer, and replicate the data (primary + standby). No single point of failure.
- *"How do you handle a ticket-sale spike?"* CDN for static files, cache hot reads in Redis, a waiting room in
  front, autoscale the services, and keep seat holds short and atomic in the booking database.
- *"How do you deploy without downtime?"* Rolling or canary deploys with readiness probes; database changes are
  backward compatible (expand, then contract).
- *"How do you know it's down?"* Outside probes + SLO-based alerts that page on-call, plus traces to find which
  service is slow.

## 3. Production habits we added to our free server

### 3a. Outside uptime monitor

`.github/workflows/uptime.yml` checks from GitHub's machines every 30 minutes:
`/gateway/health`, the website, `/api/v1/cities`, and that the HTTPS certificate has 14+ days left.
If anything fails, the run goes red and **GitHub emails you**. Run it now: GitHub → Actions → **uptime** → Run workflow.

### 3b. Backups that survive the server

The nightly backup CronJob now has two steps: dump to the server's disk (as before), then **upload the same file to
Oracle Object Storage** when `BACKUP_UPLOAD_URL` is set. One-time setup (all Always Free):

1. Oracle console → **Storage → Buckets → Create bucket**, name `bookkaro-backups`, defaults.
2. Open the bucket → **Pre-authenticated requests → Create**: target **Bucket**, access **Permit object writes**,
   expiry one year ahead → **Create** → copy the URL (it ends in `/o/`). Treat it like a password.
3. Optional: bucket → **Lifecycle policy rules → Create**: delete objects older than 30 days.
4. Put the URL into OpenBao on the server (same way as the other secrets):
   ```bash
   # on the server, inside the repo folder
   bash deploy/server/bao.sh kv patch secret/bookkaro/app BACKUP_UPLOAD_URL='https://objectstorage...../o/'
   kubectl -n bookkaro annotate externalsecret bookkaro-secrets force-sync=$(date +%s) --overwrite
   ```
5. Test without waiting for 02:17:
   ```bash
   kubectl -n bookkaro create job --from=cronjob/postgres-backup backup-test
   kubectl -n bookkaro logs job/backup-test -c upload      # "uploaded bookkaro-....sql.gz off the server"
   ```
   The file now shows in the bucket. **A backup you never restored is only a hope**: once, restore it into a
   scratch database to prove it works.

### 3c. Keep the VM from being stopped

- Oracle may **stop Always Free VMs it thinks are idle** (CPU, network and memory all under 20% for 7 days).
  Upgrading the account to **Pay As You Go** stops that; Always Free resources stay free (set a budget alert of
  $1 to be safe).
- Make the IP permanent: Compute → Instance → Attached VNICs → IPv4 addresses → edit → **Reserved public IP**.
  Then DuckDNS never needs updating.

### 3d. Monitoring outside the server (Grafana Cloud, free)

The all-in-one Grafana pod is gone from the server: it used about 1 GB of 12 GB and died together with the server
it was meant to watch. The services now send traces and metrics to **Grafana Cloud** (its free tier is far more
than this app sends).

1. Sign up at grafana.com (free, no card) → it creates a "stack" for you. Pick a region near you (e.g. UK/EU).
2. In the stack: **Connections → Add new connection → OpenTelemetry (OTLP)** (or the **OpenTelemetry** card →
   Configure). Copy the **OTLP endpoint** (ends in `/otlp`) and the **Instance ID** (a number), then
   **Generate now** a token. It is shown once.
3. On the server, in the repo folder:
   ```bash
   git pull
   bash deploy/server/grafana-cloud.sh https://otlp-gateway-prod-....grafana.net/otlp <instance-id>
   # paste the token when asked (hidden). It checks the key, stores everything in OpenBao and restarts the
   # services one at a time.
   ```
4. After 5-10 minutes: Grafana Cloud → **Explore** → *Tempo* (search traces by service) or *Prometheus*
   (`http_server_requests_seconds_count`). One booking shows as one trace across gateway → booking → payment.

Until you do this, nothing is exported (no errors either); every log line still carries its trace id. Locally,
`docker compose` still runs Grafana on http://localhost:3001 for learning.

### 3e. Lessons from the outage of 10 Dec 2026

What happened: the VM had 1 CPU / 6 GB, ran out of memory and froze. After resizing, a deploy restarted all six
Java services at once; with the old copies still waiting, **12 JVMs shared 2 CPUs**, none started within the
3-minute startup probe, Kubernetes killed and restarted them, forever (`CrashLoopBackOff`).

What we changed, and the production idea behind each:

| Change | Idea |
|---|---|
| Server 2 OCPUs / 12 GB / 100 GB disk | **capacity planning**: reserve headroom for deploys, not just for steady state |
| CPU *requests* lowered to what the services really need at rest | requests are a **reservation** for the scheduler; limits/bursts are separate |
| Startup probe 3 → 10 minutes | probes must match the **worst** case (cold start under load), or they cause the outage |
| CI deploys only changed images (`scripts/ci-changes.sh`) | **small blast radius**: one change → one service restarts |
| CI smoke test made quick; full story by hand | fast feedback on every push, deep checks when you choose |
| Monitoring in Grafana Cloud, uptime check in GitHub | **observe from outside** what you want to keep alive |

## 4. When the site is down (runbook)

Work from the outside in, the same order as the HLD:

| # | Check | Command / place | If it fails |
|---|---|---|---|
| 1 | Is the VM running? | Oracle console → Compute → Instances | **Stopped** → Start. Running but no answer → Reboot. Wait 5 min |
| 2 | Does DNS point to it? | `dig +short bookkaro-talha.duckdns.org` must print the VM's public IP | update the IP on duckdns.org |
| 3 | Can I reach the server? | `ssh bookkaro` (or `ssh -i <key> opc@<ip>`) | timeout → back to 1; check the VCN security list allows 22, 80, 443 |
| 4 | Is Kubernetes up? | `kubectl get nodes` → `Ready` | `sudo systemctl restart k3s` |
| 5 | Which pods are sick? | `kubectl -n bookkaro get pods` | `kubectl -n bookkaro describe pod <name>` (events at the bottom) and `logs <name> --previous` |
| 6 | Is Argo CD in sync? | `kubectl -n argocd get applications` → `Synced  Healthy` | read the app's message; often a bad image tag |
| 7 | HTTPS / ingress | `kubectl -n bookkaro get certificate,ingress` | `describe certificate` – rate-limit or DNS problem |
| 8 | Disk or memory full? | `df -h /` and `free -h` | `sudo k3s crictl rmi --prune` to delete old images |

After it is back: write down **what broke, how you noticed, how long it took, and what stops it next time**.
That short note is a **post-mortem**, and it is what senior engineers are expected to write.
