# Live demo: "from git push to live" in 10 minutes

For a technical audience. Slides carry the explanations; the live part proves it works. The trick: **push the
change at minute 1**, then talk while the pipeline runs (a frontend-only change takes about 6-8 minutes end to end).

## The day before

- [ ] The site opens, `curl -s https://bookkaro-talha.duckdns.org/gateway/health` returns UP, and `git status` is clean.
- [ ] The last CI run on `main` is green. If not, fix it first: a red pipeline on stage is the worst start.
- [ ] Pick a fresh run in GitHub → Actions as a **backup**: if the live run is slow, you show that one.
- [ ] `ssh bookkaro` works (to show pods and to nudge Argo CD).
- [ ] Laptop: notifications off, Terminal font large (⌘+), browser zoom 125%.

## 30 minutes before

Check the site once more, then open these tabs, in this order:

1. **The live site** https://bookkaro-talha.duckdns.org (scroll to the footer: "Live version …").
2. **GitHub Actions** of the repo.
3. **The slides.**
4. **Terminal** in the repo folder, plus a second tab with `ssh bookkaro`.
5. *(Optional)* **Argo CD**: in a third tab `ssh -L 8080:localhost:8080 bookkaro`, then on the server
   `kubectl -n argocd port-forward svc/argocd-server 8080:80`, then http://localhost:8080.

## The 10 minutes

| Time | Do | Say (short) |
|---|---|---|
| 0:00 | Slide **HLD** | "One request: DNS → Traefik (HTTPS) → Spring Cloud Gateway (JWT check, rate limit, routing) → the owning service → its own database. Services talk through Kafka events." |
| 1:00 | **Live:** make the change and push (commands below) | "I change one heading on the home page and push. That's ALL I do: no server login, no copying files." |
| 2:00 | GitHub → Actions → the new run → **What changed?** job → summary | "CI first asks what changed. Only `frontend`: the six Java services are not rebuilt or restarted. Small blast radius." |
| 3:00 | Slide **Pipeline** | "Tests → image for Intel AND ARM → pushed to GHCR → the last job commits the new version into git." |
| 4:00 | Slide **GitOps + secrets** | "The server pulls; CI never logs in to it. Git is the truth, so rollback is `git revert`. Passwords live in OpenBao, never in git." |
| 5:00 | Slide **Safety nets** | "Probes, zero-downtime rolling update, an uptime check from outside, off-server backups, monitoring outside the server." |
| ~6:30 | When the run is green: show the bot commit `deploy: oracle -> abc1234 (frontend)`. Nudge Argo CD (command below) | "Argo CD checks git every 2 minutes; I'm just asking it to look now." |
| ~7:30 | Refresh the **live site**: new heading + footer **Live version abc1234 · deployed seconds ago** | "Same commit id as my push. That's the proof it's live." |
| 8:00 | Slide **Rollback** (or do it live if there's time) | "To undo: revert the deploy commit. Argo CD puts the previous image back within 2 minutes." |
| 8:30 | Slide **Lessons from a real outage** | "1 CPU / 6 GB → frozen server; 12 JVMs on 2 CPUs → crash loop. Fixes: capacity, longer startup probe, deploy only what changed." |
| 9:30 | Questions | |

## The commands

**Minute 1, the change (on your Mac):**

```bash
git pull
# change one visible heading on the home page
sed -i '' 's/Movies in {city}/Now showing in {city}/' frontend/src/features/movies/HomePage.jsx
git diff --stat                    # 1 file changed
git commit -am "Home page: 'Now showing in <city>'"
git push
git log --oneline -1               # remember this id: it will appear in the footer
```

**Minute ~6, make Argo CD look now** (instead of waiting up to 2 minutes; second Terminal tab, on the server):

```bash
kubectl -n argocd annotate application bookkaro argocd.argoproj.io/refresh=normal --overwrite
kubectl -n bookkaro rollout status deploy/frontend      # "successfully rolled out"
kubectl -n bookkaro get pods -l app.kubernetes.io/name=frontend
```

**Rollback (live, if you have 2 minutes left):**

```bash
git pull                                            # get the robot's deploy commit
git log --oneline -3                                # find "deploy: oracle -> abc1234 (frontend)"
git revert --no-edit <that deploy commit id>
git push                                            # Argo CD restores the previous frontend image
```

Explain the subtlety if asked: this rolls back **what runs**; the source change is still in git. The next push
that touches the frontend would deploy it again, so a permanent undo also reverts your own commit.

**After the demo (put the heading back):**

```bash
git pull && git revert --no-edit <your heading commit id> && git push
```

## If something goes wrong on stage

| Problem | What to do |
|---|---|
| CI is slow (queue, big run) | Keep talking with the slides; show the **backup run** you picked the day before |
| A job is red | Open it, show the error, say "this is exactly why CI exists: it stopped a broken change from reaching users". Show the backup run |
| Green, but the site still shows the old version | Nudge Argo CD (command above); `kubectl -n argocd get applications` must say `Synced Healthy` |
| The site is down | Show it locally: `docker compose up -d` + http://localhost:3000, and the **uptime check** that already emailed you |

## Likely questions (one-line answers)

- **Why Kubernetes on one server?** To learn and show the real tools (Argo CD, probes, rolling updates) for free;
  in production the same manifests run on a managed cluster across 3 zones.
- **Why both Traefik and a gateway?** Ingress = the cluster's door (domain, HTTPS); gateway = the app's router
  (API routes, JWT, rate limits).
- **How do secrets reach the pods?** OpenBao → External Secrets Operator → a Kubernetes Secret → env vars.
- **How fast is a deploy?** Frontend-only ~6-8 min end to end; a backend change ~15-25 min (tests with
  Testcontainers, end-to-end test).
- **Downtime?** None: `maxUnavailable: 0`, the old pod serves until the new one passes its readiness probe.
- **What would you add for real production?** Canary releases, 3 zones, managed databases with standby, alerts
  that page on-call. See [PRODUCTION_EXPLAINED.md](PRODUCTION_EXPLAINED.md).
