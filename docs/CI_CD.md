# From Git to the live site

```mermaid
sequenceDiagram
  autonumber
  participant Git as GitHub main
  participant CI as GitHub Actions CI
  participant Registry as GHCR
  participant CD as GitHub Actions CD
  participant Argo as Argo CD on K3s
  participant Cluster as K3s workloads
  participant Live as BookKaro over HTTPS

  Git->>CI: Source commit pushed
  CI->>CI: Test Java and React, validate manifests
  CI->>Registry: Publish eight ARM64 images tagged with the source SHA
  CI-->>CD: Successful run and its source SHA
  CD->>Git: Publish release commit with all eight tags
  Argo->>Git: Read deploy/kubernetes from main
  Argo->>Cluster: Apply the desired deployments
  Cluster->>Registry: Pull the pinned images
  Cluster->>Live: Roll out the release
  CD->>Live: Check version.json, homepage, gateway and catalog
  Live-->>CD: Confirm expected frontend SHA and healthy routes
```

## CI tests and publishes

[ci.yml](../.github/workflows/ci.yml) runs Maven `verify`, frontend lint, tests and build, and renders the deployment manifests for schema checks. Pull requests run those checks. Successful tests on `main` enable the image jobs, which build all eight ARM64 images and publish each with the full source commit SHA. Backend images package the jars produced by Maven. Native ARM runners match the Oracle VM. Docker Compose remains the way to build for your laptop.

Every push to `main` can produce a release, including documentation changes. Building all images together avoids guessing which images an interrupted or superseded run already published. The validation checks standard Kubernetes schemas. Argo CD, Traefik and cert-manager custom resource behaviour is verified on the cluster.

## CD publishes the desired state

[cd.yml](../.github/workflows/cd.yml) runs after successful CI on `main` in this repository. It checks that the tested source commit is still the tip of `main`, sets all eight image tags in [kustomization.yaml](../deploy/kubernetes/kustomization.yaml) and validates the result. Only CD has permission to write Git content. Its bot commit is pushed normally, so Git rejects it if another commit wins the race. CD skips an obsolete CI run. A new push triggers CI for the new tip.

Argo CD detects the release commit and applies it in K3s. Actions need GitHub and GHCR access. The VM needs pull access to the images and read access to Git. If rules on `main` require changes through pull requests, configure an authorised release bot or adjust the repository's release policy before enabling this workflow. The current workflow expects its GitHub token to be allowed to push.

The smoke job waits for `/version.json` to report the expected frontend SHA, then checks the homepage, gateway health and catalog API. It samples public routes. Use the Argo CD Application status and Kubernetes rollout status to verify the whole release. The [uptime workflow](../.github/workflows/uptime.yml) also checks the public site and certificate periodically.

## Roll back a release

Find the last known-good image tags in Git or revert the latest `deploy:` commit when that revert contains only the desired image changes. Check Flyway migrations and database compatibility first. Restore or fix the database separately if the older application cannot read the current schema.

Create the rollback commit with `[skip ci]` in its message so CI leaves the restored tags in place. If using a pull request, ensure the commit that lands on `main` carries that marker. Argo CD reconciles the rollback from Git. Check Argo CD, the pod rollouts and the public `/version.json`. The next normal push can publish a new release.

## Test the full flow

Use a disposable ARM64 VM, a separate hostname and a staging ref in the Argo Application. Follow [DEPLOY.md](DEPLOY.md), verify HTTPS and the first rollout, then change the pinned tags to a second published release. Check the public version and API, restart a pod and verify the PostgreSQL data survives. Revert the test tag change and confirm the previous version returns. To exercise the Actions publish and push permissions end to end, use a staging repository with its own `main` and site settings.
