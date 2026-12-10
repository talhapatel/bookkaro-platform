# Kubernetes for beginners — explained with BookKaro

You already run BookKaro with `docker compose up`. This guide explains, from zero, how the **same app**
runs on **Kubernetes** (often written **K8s**), and why companies use it.

---

## 1. Why do we need Kubernetes at all?

Docker Compose is perfect on ONE laptop. In production you have different questions:

| Question in production | Docker Compose | Kubernetes |
|---|---|---|
| A container crashes at 3 am. Who restarts it? | `restart:` on one machine | restarts it automatically, on any machine |
| The machine itself dies? | everything is down | moves the containers to a healthy machine |
| 10x traffic on a Friday release? | edit the file, restart | adds copies automatically (autoscaling) |
| New version without downtime? | stop, start = downtime | rolling update: new pods first, old ones after |
| How do containers find each other on 20 machines? | one Docker network | built-in DNS + load balancing (Services) |

**Kubernetes is a robot operations engineer.** You write down *what you want*
("2 booking pods, 1 database, this config"), and it works day and night to make reality match.
That idea is called **desired state** (or *declarative* configuration).

## 2. The words you must know (with a picture in your head)

Think of the cluster as a **cinema company** 🎬:

| Kubernetes word | Cinema analogy | In BookKaro |
|---|---|---|
| **Cluster** | the whole cinema company | your Docker Desktop Kubernetes |
| **Node** | one cinema building (a machine) | Docker Desktop = 1 node |
| **Pod** | one employee doing a job; the smallest thing K8s runs (1+ containers) | `booking-service-6f9c...-x2kq` |
| **Deployment** | HR rule "always keep 2 ticket sellers on duty" — replaces anyone who leaves | one per service: `booking-service`, `payment-service`…, plus `gateway` (2 pods), `frontend`, `redis` |
| **StatefulSet** | like a Deployment, but each employee has a **fixed name and own locker** | `postgres-0`, `kafka-0` with their own disks |
| **Service** | the ticket counter phone number — callers don't care which employee answers | `booking-service:8083`, `postgres:5432` — this IS our service discovery |
| **ConfigMap** | the notice board with non-secret settings | `services-config` (DB host, Kafka, service URLs…), `assistant-config` |
| **Secret** | the locked drawer with passwords | `bookkaro-secrets` (DB password, JWT secret, payment keys) |
| **PersistentVolumeClaim (PVC)** | "I need a 2 GB storage locker" | database and Kafka data survive pod restarts |
| **Probe** | the manager asking "are you alive? ready for customers?" | Spring Boot `/actuator/health/liveness` + `/readiness` |
| **Namespace** | a separate floor of the building | everything lives in namespace `bookkaro` |
| **Job** | a one-time task, retried until done | `ollama-pull-models` downloads the AI models |
| **HPA** | "hire temporary staff when it's busy" | booking / catalog: 1 → 3 pods when CPU > 70 % |
| **init container** | a helper that runs to completion before the main container starts | `create-database`: each service creates its own database if missing |
| **PDB** | "never send everyone on break at once" | add one when a service runs ≥ 2 replicas in production |
| **kubectl** | your walkie-talkie to the cluster | `kubectl get pods` |

## 3. Docker Compose → Kubernetes, side by side

| `docker-compose.yml` | `k8s/` | Why it's different |
|---|---|---|
| `services.booking-service` (and the 5 others) | `base/services/booking-service.yaml` → **Deployment** + **Service** | Deployment manages copies; Service gives them one stable address |
| `services.gateway` | `base/app/gateway.yaml` (NodePort 30080) | the single entry point of the cluster |
| `services.postgres` + `volumes.pgdata` | `base/data/postgres.yaml` → **StatefulSet** + volume claim | databases need a stable identity and their own disk |
| `environment:` (the `x-spring-service` anchor) | `base/services-config.yaml` → **ConfigMap** | config is separate from the image and can change without rebuilding |
| `.env` with passwords | `components/demo-secrets/secrets.env` → **Secret** (generated); production: OpenBao → External Secrets | secrets are a separate, access-controlled object |
| `depends_on` + the `db-init` job | **initContainer** `create-database` + **probes** | K8s doesn't order startup; pods wait/retry until ready |
| `healthcheck:` | **startup / liveness / readiness probes** | three different questions, three different reactions (below) |
| `ports: "3000:80"` on the gateway | gateway Service `type: NodePort` (30080) | on a real cluster: Gateway API / cloud load balancer |
| `docker compose up --scale booking-service=2` | `replicas` / HPA | more pods = no downtime if one dies; Kafka spreads the work |

## 4. How a request travels inside the cluster

```mermaid
flowchart LR
    U[Your browser<br/>localhost:30080] --> GS[Service: gateway<br/>NodePort 30080]
    GS --> G1[gateway pods<br/>nginx]
    G1 -- / --> FE[Service: frontend]
    G1 -- /api/v1/bookings --> BS[Service: booking-service:8083]
    G1 -- /api/v1/payments --> PS[Service: payment-service:8084]
    G1 -- /api/v1/... --> OS[identity · catalog · notification · assistant]
    PS -- /internal ask --> BS
    BS --> B1[booking pod 1] & B2[booking pod 2]
    B1 & B2 --> PG[(postgres-0: booking_db, payment_db, ...)]
    B1 & B2 <--> K[[kafka-0<br/>booking-events, payment-events]]
    PS <--> K
```

payment-service calls `http://booking-service:8083`. `booking-service` is not a machine name — it's the **Service
name**, and Kubernetes' built-in DNS turns it into a ready pod's address, even after pods are replaced or scaled.
That is **service discovery** without Eureka (see [MICROSERVICES.md](MICROSERVICES.md#3-service-discovery-why-no-eureka)).
The gateway uses the full name (`booking-service.bookkaro.svc.cluster.local`) because nginx does its own DNS lookups.

## 5. The three probes (most asked in interviews)

Every service exposes Spring Boot Actuator health groups, and `base/services/*.yaml` wire them up:

| Probe | Question | If it fails… | Our setting |
|---|---|---|---|
| **startupProbe** | "Have you finished starting?" | keep waiting (up to 3 min); other probes are paused | JVM + Flyway + demo data take time |
| **livenessProbe** | "Are you alive, or stuck?" | **restart** the container | `/actuator/health/liveness` |
| **readinessProbe** | "Can you take customers right now?" | **stop sending traffic** to this pod (no restart) | `/actuator/health/readiness` |

Common mistake: pointing liveness at something external (like the database). If Postgres blips,
Kubernetes would restart ALL pods of the service for nothing. Liveness = "my process is healthy", nothing more.

## 6. Requests, limits and why there's no CPU limit

```yaml
resources:
  requests: { cpu: 100m, memory: 384Mi }   # reserved for us when the pod is placed on a node
  limits:   { memory: 768Mi }              # above this the container is killed: "OOMKilled"
```

- `100m` = 100 *millicores* = a tenth of one CPU core (six services must fit on a laptop).
- **Requests** decide *where* a pod fits. **Limits** are hard ceilings.
- We set a memory limit (a leaking JVM must not starve neighbours) but **no CPU limit**: CPU limits
  *throttle* the JVM (slow GC, slow startup) even when the machine is idle. Requests already guarantee a fair share.
- The Dockerfile uses `-XX:MaxRAMPercentage=75`, so the JVM sizes its heap from the container's memory limit.

## 7. Zero-downtime deployments (rolling update)

```yaml
strategy:
  rollingUpdate:
    maxUnavailable: 0   # never go below the current number of ready pods
    maxSurge: 1         # start ONE new pod first
```

What happens on `kubectl rollout restart deployment/booking-service`:

1. Start a **new** pod (3 pods now). Wait until its readiness probe passes.
2. Remove one **old** pod: it first leaves the Service, `preStop` waits 5 s for in-flight requests,
   then Spring's **graceful shutdown** finishes running requests.
3. Repeat for the next pod (if there are more). Users never notice.

This is also why our code is **multi-instance safe**: during a rollout, old and new pods run at the
same time. The `ClusterLock` (Postgres advisory lock) makes sure scheduled jobs and the demo-data
seeder run only once, the outbox uses `SKIP LOCKED`, rate limits and chat memory are shared via Redis/Postgres.

## 8. Run it yourself (Docker Desktop on Mac/Windows)

**One-time setup:** Docker Desktop → Settings → **Kubernetes** → *Enable Kubernetes* → Apply.
Give Docker at least **8 GB RAM** (Settings → Resources) - six services + Kafka + Postgres. Check: `kubectl get nodes` shows one node `Ready`.

```bash
cd bookkaro-platform
scripts/k8s-up.sh          # builds images, applies k8s/overlays/local, waits until everything is ready
# or with the local LLM:
scripts/k8s-up.sh ai
```

Open **http://localhost:30080** and use the app exactly as before.
(kind and minikube work too: the script loads the images into them.)

### What `scripts/k8s-up.sh` does

1. builds 8 images: `docker build --build-arg SERVICE=booking-service -t bookkaro-booking-service:local backend` for each
   service, plus frontend and gateway — the cluster runs these images.
2. `kubectl apply -k k8s/overlays/local` — `-k` = "render with Kustomize, then apply".
3. `kubectl rollout status …` — waits for Postgres, Kafka, the six services, frontend and gateway.

## 9. Ten experiments that teach you Kubernetes

Run these and watch with `kubectl -n bookkaro get pods -w` in a second terminal.

| # | Do this | What you learn |
|---|---|---|
| 1 | `kubectl -n bookkaro get all` | every object the manifests created |
| 2 | `kubectl -n bookkaro delete pod -l app.kubernetes.io/name=catalog-service --wait=false` | the Deployment **self-heals** — a new pod appears; meanwhile the seat map still works (booking has its own copy) |
| 3 | `kubectl -n bookkaro scale deployment booking-service --replicas=3` | horizontal scaling; Kafka gives each pod one partition of `payment-events` |
| 4 | `kubectl -n bookkaro logs -l app.kubernetes.io/name=booking-service -f --prefix` | logs of ALL booking pods, labelled by pod |
| 5 | `kubectl -n bookkaro describe pod <booking-pod>` | events: scheduling, image, init container, probes, restarts — the #1 debugging tool |
| 6 | `kubectl -n bookkaro rollout restart deployment/booking-service` then `rollout status` | zero-downtime rolling update |
| 7 | `kubectl -n bookkaro exec -it postgres-0 -- psql -U bookkaro -d booking_db -c "select count(*) from booking.booking"` | run commands inside a pod |
| 8 | `kubectl -n bookkaro delete pod postgres-0`, then check your bookings still exist | the **PersistentVolume** keeps data across pod restarts |
| 9 | `kubectl -n bookkaro scale deployment notification-service --replicas=0`, book a ticket, scale back to 1 | the e-ticket still arrives: Kafka kept the event until the consumer came back |
| 10 | Change `TRACING_SAMPLING` in `services-config.yaml`, `kubectl apply -k k8s/overlays/local`, `rollout restart` | config lives outside the image |

## 10. When something goes wrong (the 4 classic errors)

| Status you see | Meaning | Usual fix |
|---|---|---|
| `ImagePullBackOff` / `ErrImageNeverPull` | the node can't find the image | build it: `scripts/k8s-up.sh` (kind/minikube: images must be *loaded*) |
| `CrashLoopBackOff` | the container starts and dies again and again | `kubectl logs <pod> --previous` shows the crash |
| `Pending` | no node has enough CPU/memory for the requests | give Docker more RAM, or lower `requests` |
| `Running` but `0/1 READY` | readiness probe failing | `kubectl describe pod` → *Events*; often still starting or DB unreachable |
| `Init:0/1` | the init container is still waiting (here: for Postgres) | `kubectl logs <pod> -c create-database` |

## 11. Kustomize: one base, many environments

```
k8s/
├── base/                     the whole platform: services/ (6), app/ (gateway, frontend), data/, observability/
├── components/ai/            optional feature: Ollama + switch AI on (a Kustomize "component")
├── overlays/local/           your laptop: images bookkaro-*:local
├── overlays/local-ai/        local + the AI component
├── overlays/ghcr/            the images CI published to GitHub Container Registry
└── optional/gateway-api.yaml how real clusters expose HTTP (Gateway API HTTPRoute, same routing table)
```

An overlay says *only what's different*. A production overlay would set registry images
(`ghcr.io/you/bookkaro-booking-service:1a2b3c4`), more replicas, bigger resources, `DEMO_DATA=false`, and take
secrets from a secret manager. Preview what will be applied with `kubectl kustomize k8s/overlays/local`.

The CI pipeline renders every overlay and validates it against the Kubernetes API schema (kubeconform),
so a typo in YAML fails the build instead of the deployment.

## 12. From your laptop to a real cluster (what changes)

| Laptop | Production |
|---|---|
| images built locally | CI pushes versioned images to a registry (GHCR, ECR, Artifact Registry) |
| nginx gateway on NodePort 30080 | **Gateway API** HTTPRoute + a cloud load balancer + TLS certificates (cert-manager) |
| one Postgres StatefulSet with 6 databases | a managed database per service (RDS, Cloud SQL) with backups and failover |
| single Kafka pod | 3+ brokers via Strimzi operator or a managed Kafka |
| `secrets.env` in git (demo!) | External Secrets Operator + Vault/OpenBao - done in `k8s/overlays/oracle` ([PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md)) |
| `kubectl apply` by hand | GitOps: Argo CD applies what's in git automatically - done in `gitops/` ([PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md)) |
| one node | several nodes across availability zones; PDBs + anti-affinity spread the pods |

> Note: the classic **Ingress + ingress-nginx** combination you'll see in many tutorials was retired by
> the Kubernetes project in March 2026. New setups use the **Gateway API** (see `k8s/optional/gateway-api.yaml`).

## 13. Interview questions you can now answer

- **Deployment vs StatefulSet?** Stateless & interchangeable pods vs stable names + own disk per pod.
- **Liveness vs readiness?** Restart a stuck process vs temporarily stop sending traffic.
- **How do pods find each other?** Services + cluster DNS (`booking-service.bookkaro.svc.cluster.local`) - no Eureka needed.
- **How do you do zero-downtime releases?** Rolling update with `maxUnavailable: 0`, readiness probes,
  preStop + graceful shutdown, and backward-compatible DB migrations.
- **What breaks when you scale an app to N pods?** Scheduled jobs, in-memory caches/limits/sessions,
  local files. (And how BookKaro solved each one.)
- **Requests vs limits?** Scheduling guarantee vs hard ceiling; why no CPU limit for JVMs.
- **ConfigMap vs Secret?** Plain config vs sensitive values (base64-encoded, access-controlled; encrypt at rest).
