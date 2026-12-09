#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
source "$root/deploy/lib/kubectl.sh"
kubectl get cronjob medical-backup -n backup >/dev/null
if [[ "$(kubectl get cronjob medical-backup -n backup -o jsonpath='{.spec.suspend}')" == true ]]; then
  echo 'Backup job is suspended. Initialize/unseal Vault and add restricted Vault tokens first.' >&2
  exit 1
fi
active="$(kubectl get jobs -n backup -l app=medical-backup -o jsonpath='{range .items[*]}{.status.active}{"\n"}{end}' | awk '$1 > 0 {count++} END {print count+0}')"
(( active == 0 )) || { echo 'A backup job is already running.' >&2; exit 1; }
job="medical-backup-manual-$(date -u +%Y%m%d%H%M%S)"
kubectl create job "$job" -n backup --from=cronjob/medical-backup
kubectl wait --for=condition=complete "job/$job" -n backup --timeout=20m
echo "Backup job $job completed. Verify the encrypted objects and restore process in restore.md."
