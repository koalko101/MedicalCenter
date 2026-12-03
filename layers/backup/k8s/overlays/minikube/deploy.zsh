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

kubectl create namespace backup --dry-run=client -o yaml | kubectl apply -f -
kubectl create secret generic backup-secrets -n backup \
  --from-literal=age-recipient="$age_recipient" \
  --from-literal=backup-s3-endpoint="${BACKUP_S3_ENDPOINT:-http://backup-repository:9000}" \
  --from-literal=s3-access-key="${BACKUP_S3_ACCESS_KEY:-backupadmin}" \
  --from-literal=s3-secret-key="${BACKUP_S3_SECRET_KEY:-backup_dev_password}" \
  --from-literal=source-s3-access-key="${SOURCE_S3_ACCESS_KEY:-minioadmin}" \
  --from-literal=source-s3-secret-key="${SOURCE_S3_SECRET_KEY:-minioadmin}" \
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
