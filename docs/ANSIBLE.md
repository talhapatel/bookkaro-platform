# Set up BookKaro with Ansible

Run Ansible from your laptop. It connects to one Oracle Linux 9 server over SSH. Once setup finishes, GitHub Actions builds application images and Argo CD deploys them. You only need Ansible again for server setup, recovery or optional configuration.

## 1. Prepare the VM

Follow [the cloud setup steps](DEPLOY.md#7-set-up-a-new-server-once) for the VM, DNS and GitHub packages. Use a dedicated Oracle Linux 9 VM (ARM64 or x86-64), outbound internet, SSH from your IP and passwordless sudo for `opc`. Keep the SSH key outside Git.

The playbook manages firewalld, disables conflicting NetworkManager cloud routes and writes the SSH user's cluster-admin file at `~/.kube/config`. The server needs no repository checkout.

## 2. Prepare your laptop once

From the repository root, use Python 3.12. On macOS you can install it with `brew install python@3.12`.

```bash
python3.12 -m venv ~/.venvs/bookkaro
source ~/.venvs/bookkaro/bin/activate
python -m pip install -r deploy/ansible/requirements.txt
cd deploy/ansible
cp inventory.example.ini inventory.ini
```

Edit `inventory.ini` with your VM address and key path. Git ignores this file. Replace the examples below too. Verify the SSH fingerprint before accepting it.

```bash
chmod 600 ~/.ssh/bookkaro.key
ssh -i ~/.ssh/bookkaro.key opc@192.0.2.10 'sudo -n true'
```

Check [settings.yml](../deploy/ansible/settings.yml) for versions and the public URL. [Argo CD](../deploy/argocd/root.yaml) follows `talhapatel/bookkaro-platform` on `main`. For a fork, also update the child applications, GHCR image names, ingress and certificate settings in Git.

## 3. Install everything

From `deploy/ansible`, run

```bash
ansible-playbook -i inventory.ini site.yml
```

| Order | File | What it does |
|---|---|---|
| 1 | [site.yml](../deploy/ansible/site.yml) | Checks the target, installs Python if missing and runs the following tasks in order. |
| 2 | [host.yml](../deploy/ansible/host.yml) | Installs packages and configures the firewall and pod networks. |
| 3 | [installer.yml](../deploy/ansible/installer.yml) | Verifies k3s and Helm downloads against release checksums. Starts Kubernetes with systemd. |
| 4 | [cluster.yml](../deploy/ansible/cluster.yml) | Installs Argo CD with Helm and applies the root application. Argo CD installs platform components, databases and services. |
| 5 | [openbao.yml](../deploy/ansible/openbao.yml) | Connects using [access.yml](../deploy/ansible/access.yml), unseals OpenBao, grants External Secrets read access and creates missing passwords. |
| 6 | [verify.yml](../deploy/ansible/verify.yml) | Waits for both secrets and checks all eight application rollouts. |

Preview the task list with `--list-tasks`. Later tasks need a running cluster, so use a disposable VM for an end-to-end test. CI checks both playbooks with `--syntax-check`.

## 4. Verify and back up

**Back up the VM's `~/.bookkaro/openbao-init.json` in encrypted storage immediately.** It contains the root token and unseal key. Back up the data volumes separately. This single-node setup has no failover and stores a copy of the key in Kubernetes for automatic unsealing. Use an external key manager and separate operator credentials before using this design for sensitive production data.

In a fresh SSH session run

```bash
kubectl get nodes
kubectl -n argocd get applications
kubectl -n bookkaro get externalsecrets,pods,certificate
```

Look for a Ready node, healthy applications and running pods. HTTPS may take a few extra minutes. To retrieve the initial password for `admin@bookkaro.dev` privately, run

```bash
kubectl -n bookkaro get secret bookkaro-secrets -o jsonpath='{.data.DEMO_ADMIN_PASSWORD}' | base64 -d
echo
```

## Optional Gemini embeddings

New installs start with AI disabled. To configure embeddings from your laptop, run the following in `deploy/ansible` and enter the API key at the hidden prompt.

```bash
ansible-playbook -i inventory.ini embeddings.yml
```

This updates only the embedding fields, waits for secret refresh, restarts the assistant and checks its provider and model. Test a real document with **AI & RAG → Embed now**. See [AI settings](AI.md) for chat configuration.

## Manage secrets

For manual changes, open a private tunnel from your laptop using your VM address and SSH key.

```bash
ssh -i ~/.ssh/bookkaro.key -L 8200:127.0.0.1:8200 opc@192.0.2.10
kubectl -n openbao port-forward svc/openbao 8200:8200
```

Keep the session open. Visit [OpenBao](http://localhost:8200) and log in privately using the token in the recovery file. Edit `secret/bookkaro/assistant` or `secret/bookkaro/app`. Preserve the other fields. Never paste credentials into Git or command arguments.

In another SSH session request a refresh and wait for the refresh time to advance with Ready=True.

```bash
kubectl -n bookkaro annotate externalsecret assistant-settings force-sync=$(date +%s) --overwrite
kubectl -n bookkaro get externalsecret assistant-settings -w
```

Press Ctrl+C, then run `kubectl -n bookkaro rollout restart deploy/assistant-service`. For shared app settings use `bookkaro-secrets` and restart the affected deployments. Database password changes also require a coordinated database update. Sign out and close the tunnel.

## Retry safely

Run one setup at a time. Fix the problem, then rerun the same command. The playbook keeps installed k3s and Helm versions, reapplies the access policy and leaves existing app secrets alone. Changing a version in settings does not upgrade an existing k3s or Helm installation.

- **Existing VM** — Use the original SSH account. The playbook accepts the earlier CLI recovery file format. If the recovery file and volume disagree, check the volume and restore its matching backup. Never delete the recovery file to bypass this check.
- **Pods still starting** — Check `kubectl -n bookkaro get events --sort-by=.metadata.creationTimestamp` and [troubleshooting](DEPLOY.md#9-when-the-site-is-down).
