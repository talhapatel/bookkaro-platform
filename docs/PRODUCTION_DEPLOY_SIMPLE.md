# How BookKaro runs "like production" — explained simply

> For students. No Kubernetes knowledge needed. The detailed version for engineers is
> [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md).

---

## 1. The big idea in one minute

Before, our app ran on one free server with **Docker Compose**. It worked, but it was like running a restaurant
where the owner cooks, serves, keeps the safe key in his pocket, and changes the menu by walking into the kitchen.

Now the same free server runs like a real company's system:

- **Kubernetes** is the **restaurant manager**: it starts every part of the app, restarts anything that crashes,
  and only sends customers to tables that are ready.
- **Argo CD** is the **manager who follows the rule book**: the rule book is our **Git repository**. Whatever is
  written there is what runs. Nobody changes the kitchen by hand.
- **OpenBao** is the **bank locker** for passwords and keys. The app never sees the locker; a trusted helper
  (**External Secrets Operator**) brings it exactly what it needs.

Still costs **£0**: Oracle's free server + only free, open-source tools.

---

## 2. Before and after

| Question | Before (Docker Compose) | Now (production style) |
|---|---|---|
| Who starts and watches the app? | Docker Compose | **Kubernetes** (a small version called **k3s**) |
| How do services find each other? | by container name | by **Service name** (like a phone contact) |
| Where are passwords? | a `.env` file on the server | **OpenBao** (a free Vault) |
| How do I release new code? | SSH into the server, run a script | **git push** — the rest is automatic |
| How do I undo a bad release? | fix it by hand | **git revert** |
| Who builds the app images? | the server itself | **GitHub Actions** (CI), once, for Intel and ARM |

---

## 3. New words, with everyday examples

| Word | What it really is | Think of it as |
|---|---|---|
| **Container** | your app packed with everything it needs | a lunch box: food + spoon, ready to eat anywhere |
| **Image** | the recipe/template to make containers | the photo of the lunch box you can copy |
| **Kubernetes (k8s)** | software that runs and watches containers | the restaurant manager |
| **k3s** | a small, official Kubernetes for one machine | a manager for a small restaurant |
| **Pod** | one running copy of a service | one waiter on duty |
| **Deployment** | "always keep N pods of this running" | "we always need 2 waiters on the floor" |
| **Service** | a fixed name that points to the healthy pods | the reception desk: you ask for "booking", it sends you to a free waiter |
| **Probe** | a health check Kubernetes runs on each pod | the manager asking "are you ready to serve?" |
| **Ingress (Traefik)** | the front door from the internet | the restaurant's main entrance |
| **GitOps** | Git is the single source of truth for what runs | the rule book that everyone follows |
| **Argo CD** | the tool that makes the cluster match Git | the manager who checks the rule book every 2 minutes |
| **OpenBao** | open-source Vault: stores secrets encrypted | a bank locker |
| **External Secrets Operator (ESO)** | copies secrets from OpenBao into Kubernetes | the trusted bank employee who fetches from the locker |
| **Seal / Unseal** | OpenBao starts locked and needs a key to open | the locker is locked every morning until someone opens it |
| **CI** | GitHub Actions: tests and builds on every push | the quality-check line in a factory |
| **GHCR** | GitHub's storage for our images | the warehouse where finished lunch boxes wait |

---

## 4. Story 1: what happens when I push code?

```
 You                GitHub Actions (CI)                 Git repo                  Server (Kubernetes)
  │ git push ──────► 1. run all tests
  │                  2. build 8 images (Intel + ARM)
  │                  3. store them in GHCR as :<commit id>
  │                  4. write that commit id into ───────► k8s/overlays/oracle
  │                                                            ▲
  │                                                            │ 5. Argo CD checks Git every 2 min
  │                                                            └──────────────── Argo CD
  │                                                                               6. "Git says version abc123,
  │                                                                                   cluster runs xyz789 → update!"
  │                                                                               7. new pods start one by one;
  │                                                                                  old pods stop only when
  │                                                                                  new ones are ready
```

Key points to remember:

1. **CI never logs in to the server.** It only writes to Git. This is safer: GitHub has no key to our server.
2. **Every release has an exact id** (the commit id, e.g. `abc1234`). Not "latest", which can change.
3. **Zero downtime:** Kubernetes starts the new version first and stops the old one only when the new one says "ready".
4. **Undo = `git revert`** of the "deploy" commit. Argo CD sees it and goes back to the old version.

---

## 5. Story 2: how does a password reach the app?

Real-life example: you keep jewellery in a **bank locker**. You don't carry the locker around. When you need a
necklace, a trusted bank employee brings it to you.

```
OpenBao (bank locker)         External Secrets Operator (bank employee)         Kubernetes        App
secret/bookkaro/app   ◄──1. "I am ESO, here is my ID badge"
  DB_PASSWORD               (its Kubernetes identity — no password needed)
  JWT_SECRET          ──2. OpenBao checks the badge with Kubernetes,
  ...                       allows READ-ONLY access to bookkaro/* only
                      ──3. ESO copies the values ───────────────────► Secret "bookkaro-secrets"
                                                                                 │ 4. given to the app
                                                                                 ▼    as environment variables
                                                                           booking-service reads JWT_SECRET
```

Why is this better than a `.env` file?

- **Encrypted** inside OpenBao, and **never in Git**.
- **Least privilege:** ESO can only *read*, and only `bookkaro/*`.
- **History:** every change is a new version; you can roll back a bad change.
- **No app code changed:** the Java services still just read environment variables.

What about "arguments" (settings)? Some settings change per environment, like the AI model or the public URL.
We keep those in OpenBao too (`secret/bookkaro/assistant`). Settings that are the same everywhere (like
`KAFKA_BOOTSTRAP: kafka:9092`) stay in Git, in a ConfigMap, so they are reviewed like code.

### Sealed? Unsealed?

OpenBao encrypts everything. When it restarts it is **sealed** (locked) — it has the data but can't read it.
It needs the **unseal key** to open. On our free server a small job checks every 2 minutes and unseals it
automatically. In a company, that key would live in a cloud key service (KMS) instead — we say this honestly in
the main guide.

Good to know: if OpenBao is sealed, **the app keeps working**, because the passwords were already copied into
Kubernetes. Only *new* changes wait.

---

## 6. Story 3: how do services find each other? (service discovery)

Think of your phone. You call "Mum", not "+44 7700 900123". If Mum gets a new number, you update the contact
once and keep calling "Mum".

In Kubernetes:

- Each service has a **Service** = a contact name, e.g. `booking-service`.
- Pods (the running copies) come and go and get new IP addresses all the time.
- Kubernetes keeps the "contact" up to date with **only the healthy pods**.
- So `payment-service` simply calls `http://booking-service:8083`. Always works.

```
payment-service ──► "booking-service" ──► Kubernetes DNS ──► [pod A ✅ ready] [pod B ✅ ready] [pod C ⏳ starting — skipped]
```

**Why no Eureka?** Eureka is an extra server where every app registers itself. Kubernetes already does this job,
for every language, with health checks built in. One less thing to run and break.

---

## 7. Which file does what?

| File / folder | In one sentence |
|---|---|
| `deploy/k3s/bootstrap.sh` | Run once on the server: installs Kubernetes, Argo CD, and hands control to Git |
| `deploy/k3s/openbao-init.sh` | Opens the locker the first time, creates access rules, puts random passwords in |
| `deploy/k3s/bao.sh` | Read or change a secret: `bash deploy/k3s/bao.sh kv get secret/bookkaro/app` |
| `deploy/k3s/dashboards.sh` | Opens Argo CD, OpenBao and Grafana screens safely through SSH |
| `gitops/root.yaml` | The first page of the rule book: "install everything in `gitops/apps/`" |
| `gitops/apps/*.yaml` | One file per thing to install: OpenBao, ESO, platform glue, BookKaro |
| `gitops/platform/secret-store.yaml` | How ESO logs in to OpenBao |
| `gitops/platform/openbao-unsealer.yaml` | The job that unlocks OpenBao after a restart |
| `k8s/base/` | The app described for Kubernetes (same for every environment) |
| `k8s/overlays/oracle/` | Only what is different on our server: image versions, secrets from OpenBao, front door, backups |
| `.github/workflows/ci.yml` | Tests, builds images, and writes the new version into `k8s/overlays/oracle` |

---

## 8. The order things start in (sync waves)

Like building a house: foundation before walls, walls before roof.

| Step | What | Why first? |
|---|---|---|
| 1 | OpenBao + External Secrets Operator | the app needs passwords before it can start |
| 2 | The glue (secret store, unsealer) | tells ESO how to reach OpenBao |
| 3 | BookKaro (6 services, database, Kafka, ...) | now everything it needs is there |

---

## 9. Try it yourself (on the server)

```bash
kubectl get applications -n argocd               # all should say Synced + Healthy
kubectl -n bookkaro get pods                     # every part of the app, and its status
kubectl -n bookkaro get svc                      # the "contact names" (Services)
kubectl -n bookkaro logs deploy/booking-service  # what booking-service is saying
bash deploy/k3s/bao.sh kv get secret/bookkaro/app   # look inside the locker (admin only!)
```

Little experiments:

1. **Self-healing:** delete a pod: `kubectl -n bookkaro delete pod -l app.kubernetes.io/name=catalog-service`.
   Watch `kubectl -n bookkaro get pods -w` — Kubernetes makes a new one at once.
2. **GitOps undo:** change a setting by hand:
   `kubectl -n bookkaro patch configmap services-config --type merge -p '{"data":{"TRACING_SAMPLING":"0.5"}}'`.
   Then `kubectl -n bookkaro get configmap services-config -o yaml | grep TRACING` — within seconds to a couple of
   minutes Argo CD has put it back to what Git says (`1.0`). Hand changes don't survive; Git wins.
3. **Service discovery:** `kubectl -n bookkaro run dns --rm -it --image=busybox:1.36 --restart=Never -- nslookup booking-service`
   — the name turns into an address.

---

## 10. Common questions

**Is it really free?** Yes: Oracle Always Free server, and k3s, Argo CD, OpenBao and ESO are all open source.

**Is this exactly what big companies do?** The *ideas and tools* are the same (Kubernetes, GitOps, Vault, External
Secrets). The difference is size and safety: many servers instead of one, managed databases, the unseal key in a
cloud key service, network rules between services.

**Why OpenBao and not HashiCorp Vault?** Same API and very similar commands, but OpenBao is fully open source and
free to use.

**Why not just keep the `.env` file?** Anyone with server access can read it, there is no history, and it is easy
to copy by mistake into Git or a chat.

**What if I change a secret?** ESO copies it within 15 minutes (or straight away if you force it), then restart the
pods so they read the new value: `kubectl -n bookkaro rollout restart deploy`.

---

## 11. Quick quiz (answers below)

1. Who actually deploys the new version to the server: GitHub Actions or Argo CD?
2. Why do we tag images with the commit id instead of `latest`?
3. What does a Kubernetes Service give you?
4. Can External Secrets Operator change a password in OpenBao?
5. OpenBao restarted and is sealed. Is the website down?

<details>
<summary>Answers</summary>

1. **Argo CD.** GitHub Actions only builds images and writes the version into Git.
2. So every release is **exact and repeatable**, and you can go back to any old version.
3. A **fixed name** (and address) that always points to the **healthy** copies of a service.
4. **No.** Its policy is read-only, and only for `bookkaro/*`.
5. **No.** The app already has its secrets in Kubernetes. Only new secret changes wait until it is unsealed.

</details>

---

## 12. Say it in an interview (30 seconds)

*"My project runs on a free Oracle server with Kubernetes. When I push code, CI tests it, builds images and writes
the new version into Git. Argo CD on the server sees the change and rolls it out with zero downtime, and I can roll
back with git revert. Services find each other through Kubernetes Services and DNS. Passwords live in OpenBao, an
open-source Vault, and External Secrets Operator gives them to the apps with read-only access, so no secret is in
Git or in a file on the server."*
