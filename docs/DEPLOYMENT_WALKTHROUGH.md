# How I deployed BookKaro

A 10-minute walkthrough of the release pipeline and the Kubernetes files. The [live demo](https://bookkaro-talha.duckdns.org) runs on one Oracle ARM64 VM.

### Diagrams for PowerPoint

Use these widescreen PNGs with the speaking notes below:

- [Request routing and HTTPS](images/diagrams/deployment-runtime.png)
- [CI/CD and the two Git commits](images/diagrams/deployment-pipeline.png)
- [Pod replacement and persistent data](images/diagrams/deployment-recovery.png)

## 1. Start with the request path

**Say:** “React and the Java services run in containers on one K3s node. DuckDNS resolves the hostname. Traefik handles HTTPS and forwards traffic to the gateway. The gateway sends page requests to React and API requests to the appropriate Java service.”

```mermaid
flowchart LR
  Visitor["Browser"] -.->|DNS lookup| DNS["DuckDNS"]
  Visitor -->|HTTPS| Entry["Traefik"]
  Issuer["cert-manager"] -.->|TLS certificate| Entry
  Entry --> Gateway["API gateway"]
  Gateway --> Web["React frontend"]
  Gateway --> Java["Java services"]
  Java --> Storage["PostgreSQL<br/>Kafka · Redis"]
```

## 2. Show how code gets to the VM

**Say:** “GitHub Actions tests the source commit, builds the eight ARM64 images and publishes them to GHCR. CD writes those image tags into Git. Argo CD reads the release commit and applies the desired state. The cluster pulls the images.”

```mermaid
flowchart LR
  Source["Source commit<br/>main"] --> CI["CI<br/>Tests and image build"]
  CI --> Registry["GHCR<br/>Eight SHA-tagged images"]
  CI --> CD["CD<br/>Update the image pins"]
  CD --> Release["Release commit<br/>main"]
  Release --> Argo["Argo CD<br/>Sync desired state"]
  Argo --> Pods["K3s<br/>Run the release"]
  Registry -->|Image pull| Pods
```

Point out the two Git commits. The **source commit** identifies what was built. The **release commit** records which images the VM should run. The smoke test checks that the public frontend reports the source SHA in `/version.json`.

| File | What to say |
|---|---|
| [docker-compose.yml](../docker-compose.yml) | Starts the application and its dependencies on a laptop. |
| [deploy/docker/create-databases.sql](../deploy/docker/create-databases.sql) | Creates the service databases for local Compose. On K3s, Java service init containers create their databases. |
| [backend/Dockerfile](../backend/Dockerfile) | Packages a tested Spring Boot jar into a runtime image. |
| [frontend/Dockerfile](../frontend/Dockerfile) | Builds React, serves it with Nginx, and exposes the build SHA through `/version.json`. |
| [.github/workflows/ci.yml](../.github/workflows/ci.yml) | Runs checks and publishes the eight ARM64 images after a successful `main` build. |
| [.github/actions/validate-deployment/action.yml](../.github/actions/validate-deployment/action.yml) | Gives CI and CD the same Kustomize render and schema check. |
| [.github/workflows/cd.yml](../.github/workflows/cd.yml) | Pins the tested SHA in Git and checks the live release. |
| [.github/workflows/uptime.yml](../.github/workflows/uptime.yml) | Periodically checks the site and certificate between releases. |
| [.github/workflows/ansible.yml](../.github/workflows/ansible.yml) and [deploy/ansible](../deploy/ansible/) | Legacy bootstrap playbooks and their syntax checks. See the [Ansible archive note](ANSIBLE.md). |

## 3. Explain the Kubernetes and bootstrap files

Open `deploy/kubernetes/kustomization.yaml` first. Follow the references from there into workloads, configuration, data, and ingress.

| File | Why I created it |
|---|---|
| [namespace.yaml](../deploy/kubernetes/namespace.yaml) | Groups the BookKaro objects so operators can inspect or restart the app as a unit. |
| [kustomization.yaml](../deploy/kubernetes/kustomization.yaml) | Lists the resources and maps each image name to a pinned GHCR tag. |
| [config.yaml](../deploy/kubernetes/config.yaml) | Creates `services-config` for shared service addresses and non-secret settings. |
| [secret.example.yaml](../deploy/kubernetes/secret.example.yaml) | Shows the two expected Secrets. The VM operator supplies the populated values privately. |
| [ingress.yaml](../deploy/kubernetes/ingress.yaml) | Defines the DuckDNS host, TLS, the HTTP redirect, and the route to the gateway Service. |
| [apps/frontend.yaml](../deploy/kubernetes/apps/frontend.yaml) | Runs the React image and gives the gateway an internal frontend address. |
| [apps/gateway.yaml](../deploy/kubernetes/apps/gateway.yaml) | Runs the entry point that validates tokens and routes requests. |
| [apps/identity-service.yaml](../deploy/kubernetes/apps/identity-service.yaml) | Runs registration, sign-in and profile APIs. |
| [apps/catalog-service.yaml](../deploy/kubernetes/apps/catalog-service.yaml) | Runs the movie, cinema and showtime APIs. |
| [apps/booking-service.yaml](../deploy/kubernetes/apps/booking-service.yaml) | Runs seat allocation and the booking lifecycle. |
| [apps/payment-service.yaml](../deploy/kubernetes/apps/payment-service.yaml) | Runs checkout, provider callbacks and refunds. |
| [apps/notification-service.yaml](../deploy/kubernetes/apps/notification-service.yaml) | Stores inbox events and streams notifications to the browser. |
| [apps/assistant-service.yaml](../deploy/kubernetes/apps/assistant-service.yaml) | Runs the LLM chat, tool calls and policy indexing. It reads provider credentials from `assistant-settings`. |
| [data/postgres.yaml](../deploy/kubernetes/data/postgres.yaml) | Runs shared PostgreSQL with separate service databases and a persistent volume. |
| [data/kafka.yaml](../deploy/kubernetes/data/kafka.yaml) | Runs the event broker and persists its data on a volume. |
| [data/redis.yaml](../deploy/kubernetes/data/redis.yaml) | Runs the cache and rate-limit store. |
| [argocd/application.yaml](../deploy/argocd/application.yaml) | Tells Argo CD to watch `main`, render `deploy/kubernetes`, and sync BookKaro. |
| [argocd/cluster-issuer.yaml](../deploy/argocd/cluster-issuer.yaml) | Tells cert-manager how to issue Let's Encrypt certificates. |
| [server/install.sh](../deploy/server/install.sh) | Bootstraps a fresh ARM64 VM with K3s, Argo CD, cert-manager and the BookKaro Application. |
| [server/argocd-values.yaml](../deploy/server/argocd-values.yaml) | Tunes the platform chart for the VM and its private admin UI. |
| [server/cert-manager-values.yaml](../deploy/server/cert-manager-values.yaml) | Sets certificate-controller resources and installs the custom resource definitions. |

**Point to one workload file.** For example, open `apps/assistant-service.yaml`: the Deployment describes the image, replica count and probes. The Service gives it a stable network name. The pod reads its settings from ConfigMaps and Secrets. The readiness probe controls when the pod can receive traffic.

```mermaid
flowchart LR
  Argo["Argo CD<br/>applies workload YAML"] --> Controllers["Deployment / StatefulSet<br/>keep the requested pods running"]
  Controllers --> Pods["Replacement pods"]
  Service["Service<br/>stable network name"] --> Pods
  Config["ConfigMap and Secrets"] --> Pods
  Pods -->|Stateful containers reuse| PVC["Existing persistent volumes"]
```

## 4. Demonstrate a real release without restarting anything

1. Open [GitHub Actions](https://github.com/talhapatel/bookkaro-platform/actions). Show a successful CI run and then the CD run for the same source SHA.
2. Open the corresponding `deploy:` commit and show the changed image tags in `kustomization.yaml`.
3. On the VM, show Argo CD and the workloads. Then show that the public frontend reports the deployed source SHA.

```bash
kubectl -n argocd get application bookkaro
kubectl -n bookkaro get deployments,pods,pvc,certificate
curl -fsS https://bookkaro-talha.duckdns.org/version.json
```

**Say:** “I tested recovery by deleting all 12 original BookKaro pods during a maintenance window. Kubernetes created replacements using the same volume claims and Secret values. The repeated CD smoke test passed.” The [recovery run](https://github.com/talhapatel/bookkaro-platform/actions/runs/49004705768/attempts/2) shows the test.

## 5. Sign in for the demo

| Show | Sign-in |
|---|---|
| Admin preview with show schedule and RAG search status | `admin-demo@bookkaro.dev` / `BookKaroView@1234` |
| Booking, sandbox checkout and assistant chat | `demo@bookkaro.dev` / `Demo@1234` |

Use **Admin preview** on the sign-in page. The preview is read-only. For a live RAG example, sign in as the customer and ask “Are convenience fees refunded if I cancel?” Check the cited policy section below the answer.

See [CI/CD](CI_CD.md) for the full release and rollback procedure, [Deployment](DEPLOY.md) for VM setup and recovery, and [AI](AI.md) for the tool-calling and RAG diagrams.
