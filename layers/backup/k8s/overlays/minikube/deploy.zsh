#!/usr/bin/env zsh
set -euo pipefail
umask 077

repo_root="$(cd "$(dirname "$0")/../../../../.." && pwd)"
state_dir="${XDG_STATE_HOME:-$HOME/.local/state}/med-center"
identity_file="$state_dir/backup-age.key"
mkdir -p "$state_dir"
chmod 700 "$state_dir"

if ! command -v age-keygen >/dev/null 2>&1; then
  print -u2 "age-keygen is required. Install age before deploying the backup layer."
  exit 1
fi
if [[ ! -s "$identity_file" ]]; then
  age-keygen -o "$identity_file"
  chmod 600 "$identity_file"
fi
age_recipient="$(age-keygen -y "$identity_file")"
rgw_endpoint="http://rook-ceph-rgw-medical.rook-ceph.svc.cluster.local:80"
backup_access="$(kubectl get secret medical-backups -n backup -o jsonpath='{.data.AWS_ACCESS_KEY_ID}' | base64 --decode)"
backup_secret="$(kubectl get secret medical-backups -n backup -o jsonpath='{.data.AWS_SECRET_ACCESS_KEY}' | base64 --decode)"
source_access="$(kubectl get secret medical-files -n med-center -o jsonpath='{.data.AWS_ACCESS_KEY_ID}' | base64 --decode)"
source_secret="$(kubectl get secret medical-files -n med-center -o jsonpath='{.data.AWS_SECRET_ACCESS_KEY}' | base64 --decode)"

kubectl create namespace backup --dry-run=client -o yaml | kubectl apply -f -
kubectl create secret generic backup-secrets -n backup \
  --from-literal=age-recipient="$age_recipient" \
  --from-literal=backup-s3-endpoint="$rgw_endpoint" \
  --from-literal=s3-access-key="$backup_access" \
  --from-literal=s3-secret-key="$backup_secret" \
  --from-literal=source-s3-endpoint="$rgw_endpoint" \
  --from-literal=source-s3-access-key="$source_access" \
  --from-literal=source-s3-secret-key="$source_secret" \
  --from-literal=gateway-db-user="${GATEWAY_DB_USER:-gateway}" \
  --from-literal=gateway-db-password="${GATEWAY_DB_PASSWORD:-gateway_dev_password}" \
  --from-literal=keycloak-db-user="${KEYCLOAK_DB_USER:-keycloak}" \
  --from-literal=keycloak-db-password="${KEYCLOAK_DB_PASSWORD:-dev_keycloak_password}" \
  --from-literal=medical-db-user="${MEDICAL_DB_USER:-medical}" \
  --from-literal=medical-db-password="${MEDICAL_DB_PASSWORD:-medical_dev_password}" \
  --from-literal=storage-db-user="${STORAGE_DB_USER:-storage}" \
  --from-literal=storage-db-password="${STORAGE_DB_PASSWORD:-storage_dev_password}" \
  --from-literal=vault-address="${VAULT_ADDR:-http://vault.med-center.svc.cluster.local:8200}" \
  --from-literal=vault-token="${VAULT_TOKEN:-dev-storage-root-token}" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl apply -k "$repo_root/layers/backup/k8s/overlays/minikube"
