# Deploy BookKaro on an Oracle VM

The [deployment walkthrough](DEPLOYMENT_WALKTHROUGH.md) explains each deployment file and links the live demo steps.

Docker Compose runs BookKaro on your laptop. The public demo uses an ARM64 Oracle Linux VM running K3s. Argo CD runs inside the cluster and applies the desired state from Git.

## Public request path

```mermaid
flowchart LR
  Browser["Browser"]
  DNS["DuckDNS<br/>Publishes the VM's public IP"]
  ACME["Let's Encrypt"]

  Browser -.->|DNS lookup| DNS
  Browser -->|HTTPS on 443| Traefik
  ACME -->|HTTP-01 challenge on 80| Traefik

  subgraph VM["Oracle ARM64 VM · single K3s node"]
    Traefik["Traefik ingress"]
    Gateway["BookKaro gateway"]
    Web["React frontend"]
    APIs["Java services"]
    Storage["PostgreSQL · Kafka · Redis"]
    CertManager["cert-manager"]
    TLS["bookkaro-tls Secret"]

    Traefik --> Gateway
    Gateway -->|Web and version routes| Web
    Gateway -->|API routes| APIs
    APIs --> Storage
    CertManager -->|Stores the certificate| TLS
    TLS -.->|TLS termination| Traefik
  end

  CertManager -->|Requests and renews certificates| ACME
```

DuckDNS resolves the hostname to the VM. Traefik terminates HTTPS and forwards requests to the gateway. The gateway serves the React frontend and routes API calls to the Java services.

## Set up a fresh VM

1. Create an ARM64 Oracle Linux VM. The existing demo uses 2 OCPUs and 12 GB of memory. Reserve its public IP if available.
2. Allow inbound TCP 80 and 443 in the Oracle security list or network security group. Limit port 22 to your trusted source IP. On Oracle Linux with firewalld enabled, allow the web services and trust the default K3s pod and service networks.

   ```bash
   sudo firewall-cmd --permanent --add-service=http
   sudo firewall-cmd --permanent --add-service=https
   sudo firewall-cmd --permanent --zone=trusted --add-source=10.42.0.0/16
   sudo firewall-cmd --permanent --zone=trusted --add-source=10.43.0.0/16
   sudo firewall-cmd --reload
   ```

3. Point DuckDNS at the VM. For a separate installation, use a separate hostname and update both hostname entries in [ingress.yaml](../deploy/kubernetes/ingress.yaml), `PUBLIC_URL` in the private Secret file, and the GitHub repository variable `SITE_URL`. If the manifests are in a fork, update the application repository URL and give Argo access. The checked-in image references use BookKaro's public GHCR packages.
4. Clone the branch or fork containing your reviewed config on the VM. The [Argo CD application](../deploy/argocd/application.yaml) tracks `main` by default. For staging, set `targetRevision` to the staging branch before bootstrap.
5. Copy the example outside the checkout, fill in the placeholders, and run the installer. Use a random database password, JWT signing key of at least 32 bytes, and a unique demo admin password. Keep payment and AI credentials empty or disabled until configured.

   ```bash
   install -m 600 deploy/kubernetes/secret.example.yaml "$HOME/bookkaro-secrets.yaml"
   ${EDITOR:-vi} "$HOME/bookkaro-secrets.yaml"
   sudo bash deploy/server/install.sh "$HOME/bookkaro-secrets.yaml"
   ```

The installer enables Secrets encryption on fresh K3s installs and installs pinned Argo CD and cert-manager charts. It applies the Let's Encrypt issuer and one BookKaro Application, then waits for the service rollouts and HTTPS certificate. Rerunning it preserves existing Secrets, K3s installation and application data. Ready access to GitHub, GHCR and the ACME endpoint is required.

```bash
sudo /usr/local/bin/kubectl -n argocd get application bookkaro
sudo /usr/local/bin/kubectl -n bookkaro get pods,pvc,ingress,certificate
curl -fsS https://bookkaro-talha.duckdns.org/gateway/health
```

## Read the manifests

| File | Responsibility |
|---|---|
| [kustomization.yaml](../deploy/kubernetes/kustomization.yaml) | Lists app and data manifests and pins image tags |
| [apps/](../deploy/kubernetes/apps/) | Deployment and Service per component, with probes and resource requests |
| [data/](../deploy/kubernetes/data/) | PostgreSQL, Kafka and Redis, including the PostgreSQL and Kafka volume claims |
| [config.yaml](../deploy/kubernetes/config.yaml) | Shared service addresses and non-secret defaults |
| [ingress.yaml](../deploy/kubernetes/ingress.yaml) | Hostname, HTTPS certificate reference and routing to the gateway |
| [application.yaml](../deploy/argocd/application.yaml) | Tells Argo CD which Git path and namespace to reconcile |

The renderer combines these files and replaces each local image name with its pinned GHCR image. Preview exactly what Argo CD applies.

```bash
kubectl kustomize deploy/kubernetes
```

## Update settings

Pods read `bookkaro-secrets` and the assistant also reads `assistant-settings`.

```mermaid
flowchart LR
  Operator["Operator"] -->|Applies private YAML| Secrets["Kubernetes Secrets in bookkaro"]
  Secrets -->|bookkaro-secrets| Apps["BookKaro services"]
  Secrets -->|assistant-settings| Assistant["Assistant service"]
```

Edit your protected, complete Secret file and apply it to the VM. Restart the deployments that consume changed keys because running containers keep their original environment.

```bash
sudo /usr/local/bin/kubectl apply --server-side -f "$HOME/bookkaro-secrets.yaml"
sudo /usr/local/bin/kubectl -n bookkaro rollout restart deployment/assistant-service
sudo /usr/local/bin/kubectl -n bookkaro rollout status deployment/assistant-service
```

The restart above is for an assistant-only change. Back up Secrets encrypted, keep access limited to operators with Kubernetes RBAC, and restrict the K3s admin kubeconfig to the VM. Changing `DB_PASSWORD` on an initialised PostgreSQL volume also requires changing the database role password. Changing the seeded admin password in Kubernetes affects fresh databases. Rotate an existing admin account through the application or through an approved database recovery procedure.

## Migrate the existing OpenBao deployment

Use a maintenance window, before merging this refactor into the branch watched by production. Leave the current Argo CD Application named `bookkaro` in place so it retains ownership of the workload resources, including the StatefulSets.

1. Take a PostgreSQL backup and test its restore on a separate instance. Securely back up the OpenBao volume and recovery material, plus the two live Kubernetes Secrets. Verify that both ExternalSecrets are Ready and that the backup includes the current DB, JWT, admin, payment and AI settings. Check Secrets encryption with the [K3s encryption procedure](https://docs.k3s.io/cli/secrets-encrypt). If encryption is disabled, schedule the control-plane restarts in an approved maintenance window.
2. Check that no Argo sync is in progress. In the `argocd` namespace, detach the `root` Application **non-cascading**, then disable `spec.syncPolicy.automated` on `bookkaro`. Detaching root first prevents it from reverting the pause. Keep the existing workloads running. [Argo CD non-cascading deletion](https://argo-cd.readthedocs.io/en/stable/user-guide/app_deletion/).

   ```bash
   kubectl -n argocd patch application root --type merge -p '{"metadata":{"finalizers":null}}'
   kubectl -n argocd delete application root --cascade=orphan
   kubectl -n argocd patch application bookkaro --type merge -p '{"spec":{"syncPolicy":{"automated":null}}}'
   kubectl -n bookkaro delete externalsecret bookkaro-secrets assistant-settings --cascade=orphan
   kubectl -n bookkaro get secret bookkaro-secrets assistant-settings
   ```

3. Verify both Secrets have no ExternalSecret owner reference and their data matches the private backups. Stop the cutover and recover from backup if either is missing or differs. Use migrated values for future updates, including the original PostgreSQL password.
4. Preserve the currently deployed image tags in the candidate manifests. Apply the new Application spec to the existing `bookkaro` Application with `targetRevision` temporarily set to the tested commit SHA. Verify Synced and Healthy status, unchanged PVCs, HTTPS and a catalog API response. Then merge the refactor, set `targetRevision` back to `main`, and watch the release in GitHub Actions.
5. Transfer cert-manager to Helm in a separate maintenance step. Confirm the installed chart version matches the bootstrap pin and review the Helm diff or dry-run. Detach the `cert-manager` Argo Application non-cascading, keeping its CRDs and certificates, then adopt its resources with Helm 3.21.3. Verify the issuer and certificate afterwards.

   ```bash
   helm upgrade --install cert-manager cert-manager --namespace cert-manager \
     --repo https://charts.jetstack.io --version v1.21.3 \
     -f deploy/server/cert-manager-values.yaml --take-ownership --wait --timeout 10m
   kubectl apply -f deploy/argocd/cluster-issuer.yaml
   ```

6. Verify that no ExternalSecret resources remain. Detach the legacy `platform`, `external-secrets` and `openbao` Argo Applications non-cascading. Suspend the legacy unsealer CronJob and scale the OpenBao StatefulSet and External Secrets Deployments to zero after confirming the OpenBao PVC is retained on scale-down. Keep the legacy resources and backup through the recovery window.

For migration recovery, keep the legacy Git revision and the backups accessible. Restore the original objects from that revision only after confirming the target Secrets and PVCs are intact. Image rollback is covered in the [CI/CD guide](CI_CD.md#roll-back-a-release).

## When the site is down

Check DuckDNS, the VM and the Oracle firewall. Then check the workloads and certificate.

```bash
sudo /usr/local/bin/kubectl -n bookkaro get pods,pvc,events
sudo /usr/local/bin/kubectl -n bookkaro logs deployment/gateway --tail=100
sudo /usr/local/bin/kubectl -n bookkaro describe certificate bookkaro-tls
sudo /usr/local/bin/kubectl -n argocd get application bookkaro -o wide
```

Check memory and free disk on the VM with `free -h` and `df -h`. For a database backup, run `kubectl -n bookkaro exec postgres-0 -- pg_dumpall -U bookkaro` and redirect to a private file with `umask 077`. Store it encrypted off the VM. Test it against a disposable PostgreSQL 17 instance with pgvector and verify representative application records before relying on it. The single VM and its volumes are shared failure points.
