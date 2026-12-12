# Deployment files

| Path | Purpose |
|---|---|
| [server/](server/) | Repeatable ARM64 VM bootstrap and platform chart settings |
| [kubernetes/](kubernetes/) | One Kustomize directory for the BookKaro workloads |
| [argocd/](argocd/) | BookKaro Application and Let's Encrypt ClusterIssuer |
| [docker/](docker/) | Database initialization for local Docker Compose |
| [ansible/](ansible/) | Playbooks from the previous OpenBao deployment |

See [VM setup and migration](../docs/DEPLOY.md) and [releases and rollback](../docs/CI_CD.md).
