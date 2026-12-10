# CI/CD - from `git push` to a running cluster

> **CI** (Continuous Integration): every push is built and tested automatically, so `main` is always green.
> **CD** (Continuous Delivery): every green `main` produces deployable artifacts (Docker images) - and with one more
> step, deploys them. File: `.github/workflows/ci.yml` (GitHub Actions).

## 1. The pipeline

```
push / pull request
 ├─ backend (6 jobs in parallel, one per service)   mvn -pl services/<svc> -am verify
 │     unit + ArchUnit + Testcontainers integration tests (real Postgres in Docker)
 ├─ frontend                                         npm ci · lint · test · build
 ├─ k8s                                              kustomize build (local, local-ai, ghcr) | kubeconform
 └─ e2e  (after backend + frontend)                  docker compose up (ALL services) + scripts/smoke-test.sh
        │
        ▼ all green
 images (8 jobs: 6 services + frontend + gateway)    docker build · Trivy vulnerability scan
        │ only on main
        ▼
 publish to GitHub Container Registry                ghcr.io/<owner>/bookkaro-<name>:<short sha>  and  :main
```

| Job | Why it exists | Key details |
|---|---|---|
| **backend** (matrix of 6) | each service is tested on its own, in parallel - like separate teams' pipelines | `-am` also builds `common` + `contracts`; `fail-fast: false` so one red service does not hide the others; test reports uploaded on failure |
| **frontend** | broken UI never reaches main | ESLint (incl. React hooks rules), Vitest, production build |
| **k8s** | YAML mistakes are caught before a deploy | renders every overlay, validates each object against the Kubernetes 1.33 schema |
| **e2e** | proves the services work **together** (gateway routes, Kafka saga, service tokens) | the same `docker compose up` students run; prints logs on failure |
| **images** (matrix of 8) | the deployable artifact = a Docker image per component | one Dockerfile with `SERVICE` build arg for all services; layer cache in GitHub (`type=gha`); Trivy scan |
| **publish** (steps in images) | CD: `main` always has fresh images | `docker/login-action` with the built-in `GITHUB_TOKEN` (`packages: write`) - no secret to create |

Other settings worth knowing:
- `concurrency` cancels an older run when you push again to the same branch.
- `paths-ignore: docs/**, **.md` - changing documentation does not rebuild everything.
- `permissions: contents: read` by default (least privilege); only the images job may write packages.

## 2. Tags: why `:<sha>` AND `:main`

- `:1a2b3c4` (commit SHA) - **immutable**: exactly this code forever. Use it for real deployments and rollbacks.
- `:main` - **moving**: always the newest green build. Handy for a demo cluster (`imagePullPolicy: Always`).

## 3. Deploying the published images to Kubernetes

**The production-style way (GitOps):** job `gitops` writes the new SHA into `k8s/overlays/oracle` and commits it;
Argo CD on the server deploys it. CI never logs in to the server. Images are built for amd64 **and** arm64.
Full guide: [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md#4-gitops-with-argo-cd).

**By hand, on any cluster:**

```bash
kubectl apply -k k8s/overlays/ghcr          # uses ghcr.io/talhapatel/bookkaro-*:main
kubectl -n bookkaro get pods -w
```

The `ghcr` overlay only swaps image names (Kustomize `images:`) - the rest is the same base as local.
Change `talhapatel` to your GitHub user if you forked. To pin a version:

```bash
cd k8s/overlays/ghcr
kustomize edit set image bookkaro-booking-service=ghcr.io/<you>/bookkaro-booking-service:1a2b3c4
```

**Private packages** (GHCR packages are private by default for private repos): either make each package public
(GitHub → your profile → Packages → package → Settings → Change visibility), or give the cluster a pull secret:

```bash
kubectl -n bookkaro create secret docker-registry ghcr \
  --docker-server=ghcr.io --docker-username=<you> --docker-password=<a PAT with read:packages>
# then add to each Deployment:  spec.template.spec.imagePullSecrets: [{ name: ghcr }]
```

## 4. Protecting `main`

GitHub → Settings → Branches → add a rule for `main`: require a pull request, require the status checks
(`Backend booking-service`, ..., `Frontend (React)`, `Kubernetes manifests`, `End-to-end (all services)`) and
block force-pushes. Now nothing reaches `main` without passing everything.

## 5. Dependabot

`.github/dependabot.yml` opens weekly PRs for Maven (all modules), npm, the Docker base images (backend, frontend,
gateway) and the GitHub Actions themselves. CI tests each PR - merge when green.

## 6. The free public demo

The demo server runs the published images on k3s, deployed by Argo CD from `k8s/overlays/oracle`. Updating it = push
to `main`; CI pins the new images and Argo CD rolls them out. See [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md).

## 7. Next steps (how real teams continue)

| Step | Tooling | Idea |
|---|---|---|
| Deploy automatically | **Argo CD** or Flux (GitOps) | the cluster watches a Git repo of manifests; CI commits the new image SHA, Argo CD applies it |
| Environments | overlays `staging`, `prod` | promote the SAME image SHA from staging to prod after checks |
| Safer releases | Argo Rollouts, Gateway API traffic weights | canary: 10% of traffic to the new version, watch metrics, then 100% |
| Build only what changed | `paths` filters per service / Nx / Bazel | in a big monorepo, don't rebuild 6 services for a one-line change |
| Block on vulnerabilities | Trivy `exit-code: "1"` | fail the build on fixable HIGH/CRITICAL CVEs |
| Supply-chain security | SBOM + image signing (cosign) | prove which source an image came from |

## 8. Interview answer

*"Each service has its own CI job: unit, architecture and Testcontainers integration tests. An end-to-end job
starts the whole system with Docker Compose and runs a smoke test through the gateway. Green main builds one image
per service, scans it with Trivy and pushes it to GHCR tagged with the commit SHA. Deployment is a Kustomize overlay
pointing at those images; the next step is GitOps with Argo CD and canary releases."*
