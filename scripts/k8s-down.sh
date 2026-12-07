#!/usr/bin/env bash
# Deletes everything BookKaro created in the cluster (including the database disks).
set -euo pipefail
kubectl delete namespace bookkaro --ignore-not-found
echo "Namespace bookkaro deleted."
