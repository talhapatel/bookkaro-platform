# From Git to the live site

For a short presentation, see the [deployment walkthrough and file map](DEPLOYMENT_WALKTHROUGH.md).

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

## 1. Set up the release path

- Start with a running ARM64 VM, a working HTTPS hostname and a healthy BookKaro Argo CD Application. See [BookKaro VM setup](DEPLOY.md).
- In GitHub, open **Settings → Actions → General**. CD needs permission to push its release commit to `main` with the GitHub Actions token. Configure the branch rules accordingly.
- In **Settings → Secrets and variables → Actions → Variables**, set `SITE_URL` if your site uses a different hostname. The production default is `https://bookkaro-talha.duckdns.org`.
- Confirm the VM can read the Git repository and pull the eight GHCR packages. Confirm the Application tracks `main` at `deploy/kubernetes`.

On the VM, use an operator account with Kubernetes access.

```bash
kubectl -n argocd get application bookkaro
kubectl -n bookkaro get deployments,pvc,certificate
```

Expect the Application to be **Synced** and **Healthy**, the PVCs **Bound**, and the certificate **Ready**.

## 2. Test a change on a branch

1. Push your branch and open a pull request against `main`.
2. Open **Actions → CI** and select the run for the pull request.
3. Check **Backend tests**, **Frontend tests**, and **Validate deployment manifests**. Open a failed job and expand the first failed step to find its error.
4. Review the changes and merge once the checks pass.

[CI](../.github/workflows/ci.yml) runs Maven `verify`, frontend lint, tests and build, and renders Kubernetes manifests for schema validation. Pull requests stop after these checks. You can also run the checks for an existing branch from **Actions → CI → Run workflow**, or with the GitHub CLI.

```bash
gh workflow run ci.yml --ref YOUR_BRANCH
gh run list --workflow ci.yml --branch YOUR_BRANCH
```

## 3. Follow CI on main

1. Open the CI run for the commit on `main`. Record its full source SHA.
2. Wait for the three test and validation jobs. CI packages the jars produced by Maven and builds the frontend image.
3. Confirm that the eight image jobs pass. They publish `ghcr.io/talhapatel/bookkaro-<component>:<source-sha>` for ARM64. All images are built together so the release always points to a complete set.

To run a fresh release from the current tip of `main` without changing any source files, select `main` in **Run workflow**.

```bash
gh workflow run ci.yml --ref main
gh run list --workflow ci.yml --branch main
gh run watch CI_RUN_ID --exit-status
```

A successful `main` run starts CD. A failed CI run leaves the previous release in place.

## 4. Follow CD and Argo CD

1. Open **Actions → CD** and find the run for the same source commit.
2. Open **Publish desired release**. [CD](../.github/workflows/cd.yml) first checks that the source SHA is still the tip of `main`. It updates the eight image tags in [kustomization.yaml](../deploy/kubernetes/kustomization.yaml), validates the rendered manifests, and pushes a `deploy: <short-sha> [skip ci]` commit. If another change moves `main`, the stale run skips publishing or Git rejects its push. Follow CI for the new tip in that case.
3. Open Argo CD and select **bookkaro**. Its sync revision should advance to the **release commit** written by CD. The image tags in that commit point back to the **source commit** built by CI.
4. Check **Verify public release** in CD. It waits for `/version.json` to report the expected frontend source SHA and checks the homepage, gateway health and catalog API.

The public checks sample routes and can pass while some services are still finishing a rolling update. Check the Kubernetes rollouts as well.

```bash
kubectl -n argocd get application bookkaro
kubectl -n bookkaro get deployments -o custom-columns='NAME:.metadata.name,READY:.status.readyReplicas,IMAGE:.spec.template.spec.containers[0].image'
kubectl -n bookkaro rollout status deployment/assistant-service --timeout=15m
curl -fsS https://bookkaro-talha.duckdns.org/version.json
curl -fsS https://bookkaro-talha.duckdns.org/api/v1/cities
```

The [uptime workflow](../.github/workflows/uptime.yml) checks the public site and certificate between releases.

## 5. Test container recreation

Use a test VM or an agreed maintenance window. Restarting every BookKaro pod at once can interrupt the site until PostgreSQL, Kafka, the JVM services and the gateway are ready. Take a verified PostgreSQL backup first.

```mermaid
flowchart LR
  Git["Git release"] --> Argo["Argo CD applies the workload definitions"]
  Argo --> API["Kubernetes API"]
  API --> Controllers["Deployment and StatefulSet controllers"]
  Delete["Operator deletes BookKaro pods"] --> API
  Controllers --> Pods["Replacement pods"]
  Pods --> GHCR["Pinned images"]
  Pods --> Volumes["Existing persistent volumes"]
  Pods --> Secrets["Existing Kubernetes Secrets"]
```

1. Run CI on `main` and wait for CD to publish the release commit.
2. On the VM, wait for Argo CD to pick up that commit. Record the current pod UIDs and the existing PVCs. Check that the release owns the intended Deployments and StatefulSets.
3. Delete only the pods in the `bookkaro` namespace. Deployments recreate the service pods. StatefulSets recreate PostgreSQL and Kafka and mount the same claims.

   ```bash
   kubectl -n bookkaro get pods -o custom-columns='NAME:.metadata.name,UID:.metadata.uid'
   kubectl -n bookkaro get pvc -o custom-columns='NAME:.metadata.name,UID:.metadata.uid,VOLUME:.spec.volumeName'
   kubectl -n bookkaro delete pod --all --wait=false
   ```

4. Watch `kubectl -n bookkaro get pods -w`. Verify that the pod UIDs changed and the PVC UIDs and backing volume names stayed the same. The namespace, workload definitions and Secrets are needed for recreation.
5. Wait for Argo CD to be **Synced** and **Healthy** and for all app rollouts to complete. Repeat the public checks. To rerun the automated HTTP checks against the same release, open its CD run, select **Verify public release**, and choose **Re-run job**.
6. For the assistant, open **Admin → AI & RAG**, confirm that an enabled document has vectors, then sign in as a customer and ask a policy question. Confirm the answer names its source section.

## 6. Find a failure and roll back

| Where it stopped | What to check |
|---|---|
| CI tests or image build | Expand the first failed Actions step. Verify the build or test locally and push a fix. |
| CD did not write a release commit | Compare the source SHA to the tip of `main`. Check Actions write permission and branch rules. |
| Argo CD has an error | Open the BookKaro Application in Argo CD. Check its sync revision, recent sync result, and the resource that failed. |
| Pod is Pending, restarting or unable to pull | Run `kubectl -n bookkaro describe pod POD_NAME` and `kubectl -n bookkaro logs POD_NAME`. Check init container logs and storage binding for database startup failures. |
| Public smoke failed | Compare `/version.json` to the expected source SHA. Check DNS, the HTTPS certificate and gateway before testing the catalog API. |

For an image rollback, identify the previous known-good tags in Git and check Flyway and database compatibility. Revert the image-only `deploy:` commit or set the known-good tags in `deploy/kubernetes/kustomization.yaml`. Add `[skip ci]` to the commit message that lands on `main` so CI does not publish another set of images over the rollback. Verify Argo CD, the pod rollouts and the public version again. See [deployment and recovery](DEPLOY.md) for database backups, TLS and cluster access.
