# Deploy a free public demo (Oracle Cloud Always Free)

> **Next level:** the same free server run like production - Kubernetes, GitOps with Argo CD, secrets in OpenBao
> (Vault): [PRODUCTION_DEPLOY.md](PRODUCTION_DEPLOY.md). Start here first; it is the simpler path.

Goal: a link like **https://bookkaro-you.duckdns.org** (or `https://<random>.trycloudflare.com`) that you can put on
your CV and open in an interview - for **₹0 / $0 a month**.

## Why Oracle Cloud?

BookKaro needs ~5-6 GB of RAM (6 Java services + Kafka + Postgres + Redis + gateway). Free app platforms give one
512 MB container that sleeps (Render, Koyeb) or have no free tier any more (Fly.io, Railway). Oracle's
**Always Free** tier gives a real Linux server on ARM (Ampere A1): **2 CPUs + 12 GB RAM** for new accounts
(Oracle reduced it from 4 CPUs / 24 GB in June 2026 - if your console still offers more, take it), 200 GB disk and
10 TB traffic a month. All BookKaro images have ARM versions, so nothing changes in the code.

```
Internet ──► Caddy (HTTPS, ports 80/443)  or  Cloudflare tunnel
               └──► gateway (nginx) ──► 6 services ──► Postgres · Kafka · Redis        all on ONE free VM
AI: Groq's free API (the VM is too small for a local model)
```

## What you need

- Your code pushed to GitHub, and the repository **public** (the server downloads it; a public repo is also what you
  want on a CV). Private repo? Clone it yourself on the server with a token, then run `bash deploy/oracle-setup.sh` inside it.
- A card for Oracle's identity check at sign-up (Always Free resources are not charged).
- A free Groq key for the AI assistant: https://console.groq.com/keys (optional).
- ~45 minutes, most of it waiting for the first build.

## Step 1 - Create the Oracle account

1. https://www.oracle.com/cloud/free/ → **Start for free**.
2. **Home region**: pick one close to you (e.g. UK South (London), India West (Mumbai)). It can't be changed later and
   Always Free servers can only live there. Popular regions sometimes run out of free ARM capacity - see "Out of capacity" below.
3. Finish the card verification. You start with a 30-day trial credit; Always Free resources stay free afterwards.

## Step 2 - Create the server (VM)

Console → ☰ → **Compute → Instances → Create instance**:

| Field | Value |
|---|---|
| Name | `bookkaro` |
| Image | **Canonical Ubuntu 24.04** (login user `ubuntu`) - the default **Oracle Linux** also works (login user `opc`) |
| Shape | **Ampere → VM.Standard.A1.Flex**, **2 OCPUs, 12 GB** memory (must show "Always Free-eligible") |
| Networking | create a new VCN + **public** subnet, **Assign a public IPv4 address: yes** |
| SSH keys | **Generate a key pair** → download the private key (`ssh-key-*.key`) |
| Boot volume | 100 GB is fine (200 GB free in total) |

Click **Create**, wait for **RUNNING**, copy the **Public IP address**.

**Out of capacity?** ("Out of host capacity" error) - try another *availability domain* in the same form, or try
again at a different time of day; capacity frees up regularly.

## Step 3 - Open ports 80 and 443 (only for the "own domain" option)

Instance page → **Primary VNIC → Subnet → Security → the Default Security List → Add Ingress Rules**:
Source CIDR `0.0.0.0/0`, IP protocol TCP, destination port `80`; add a second rule for `443`.
(The setup script also opens them in the VM's own firewall - Oracle has two layers.)
Using the Cloudflare tunnel instead? Skip this step: the tunnel connects *outwards*, no open ports needed.

## Step 4 - (Optional) A free, stable domain name

1. https://www.duckdns.org → sign in → create a subdomain, e.g. `bookkaro-talha`.
2. Put your VM's **public IP** in the "current ip" box → **update ip**.
3. Your domain is `bookkaro-talha.duckdns.org`. Caddy will get a real HTTPS certificate for it automatically.

No domain? Leave it empty in the next step: you get a free `https://<random>.trycloudflare.com` link instead
(it changes when the server restarts - fine for a quick demo, a domain is better for a CV).

## Step 5 - Install BookKaro (one command)

On your laptop:

```bash
chmod 600 ~/Downloads/ssh-key-*.key
ssh -i ~/Downloads/ssh-key-*.key ubuntu@<PUBLIC_IP>     # Oracle Linux image: opc@<PUBLIC_IP>
```

On the server:

```bash
curl -fsSL https://raw.githubusercontent.com/talhapatel/bookkaro-platform/main/deploy/oracle-setup.sh -o setup.sh
bash setup.sh
```

It asks for your Groq key and your domain (both optional), then installs Docker, adds swap, opens the firewall,
clones the repo, creates `.env` with **random secrets**, builds and starts everything with
`./run.sh --ai-groq --public`. The first build takes ~20-30 minutes on 2 CPUs. At the end it prints:

```
  🌍 PUBLIC URL ...... https://bookkaro-talha.duckdns.org
```

and your private admin password (also stored in `~/bookkaro-platform/.env`).

## What "--public" changes

| | Local (`./run.sh`) | Public demo (`./run.sh --public`) |
|---|---|---|
| Entry point | gateway on `localhost:3000` | **Caddy** (HTTPS, Let's Encrypt) or a **Cloudflare tunnel** in front of the gateway |
| Admin login | `Admin@1234`, shown in the app | random `DEMO_ADMIN_PASSWORD` from `.env`, **hidden** in the app (`VITE_PUBLIC_DEMO=true`) |
| Secrets | demo defaults | random `JWT_SECRET` and `DB_PASSWORD` (run.sh refuses `--public` without them) |
| Help page | local links | "run it yourself" link to the GitHub repo |
| Payments | sandbox card / UPI | the same - never put real Razorpay/Stripe keys on a public demo |
| Rate limiting | per IP | per **visitor** IP (the gateway trusts `X-Forwarded-For` from the proxy) |

Files: `deploy/compose.public.yml`, `deploy/Caddyfile`, `deploy/oracle-setup.sh`.

## Day-2 operations

```bash
cd ~/bookkaro-platform
bash deploy/oracle-setup.sh            # UPDATE: pulls the latest code from GitHub and rebuilds what changed
./run.sh status                        # containers
./run.sh logs booking-service          # logs of one service
free -h && docker stats --no-stream    # memory per container
./run.sh reset && ./run.sh --ai-groq --public   # fresh demo data (deletes all bookings!)
```

Tip: push to GitHub from your laptop, then run the setup script again on the server - that's your manual CD.
(Automating it: a GitHub Actions job that SSHes in and runs the script, or Watchtower pulling the GHCR images -
see [CI_CD.md](CI_CD.md).)

## Good to know

- **Idle reclamation:** Oracle may stop Always Free VMs that look idle for 7 days (low CPU *and* network *and*
  memory). BookKaro keeps ~5 GB of RAM in use, so it normally doesn't qualify; if it ever gets stopped, just start it
  again in the console (data is kept on the disk).
- **Security:** keep `.env` private, keep payments in sandbox mode, keep the admin password secret. The demo's
  customer accounts are public on purpose - anyone can book (fake) tickets.
- **Cloudflare tunnel limits:** quick tunnels are for testing and demos (no uptime guarantee, ~100 s max per request -
  fine with Groq). For a permanent link use the domain + Caddy option.
- **Costs:** stay within the Always Free shapes (they are labelled). Don't add a load balancer or a second big VM
  unless you check the free limits first.

## Interview line

*"The live demo runs on an Oracle Cloud Always Free ARM VM: Docker Compose with six Spring Boot services, Kafka and
Postgres, Caddy in front for automatic HTTPS, secrets generated per server, and a one-command setup script that
also does updates. In a company I'd use the Kubernetes manifests and the GHCR images from CI instead."*
