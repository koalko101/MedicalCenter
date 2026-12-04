#!/usr/bin/env bash
set -euo pipefail
umask 077

overlay="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd -- "$overlay/../../../../.." && pwd)"
source "$repo_root/deploy/lib/k8s-secrets.sh"
load_project_env "$repo_root"

state_dir="${XDG_STATE_HOME:-$HOME/.local/state}/med-center"
identity_file="$state_dir/backup-age.key"
secret_file="$overlay/secrets/backup.env"
trap 'cleanup_secret_sources "$secret_file"' EXIT

kubectl create namespace backup --dry-run=client -o yaml | kubectl apply -f -

command -v age-keygen >/dev/null 2>&1 || {
  printf 'age-keygen is required to deploy the backup layer\n' >&2
  exit 1
}
mkdir -p "$state_dir"
chmod 700 "$state_dir"
if [[ ! -s "$identity_file" ]]; then
  age-keygen -o "$identity_file"
fi
chmod 600 "$identity_file"
age_recipient="$(age-keygen -y "$identity_file")"

rgw_endpoint="http://seaweedfs.med-center.svc.cluster.local:8333"
backup_access="$(secret_value med-center storage-secrets s3-access-key S3_ACCESS_KEY)"
backup_secret="$(secret_value med-center storage-secrets s3-secret-key S3_SECRET_KEY)"
source_access="$backup_access"
source_secret="$backup_secret"
vault_token="$(secret_value med-center vault-dev-secrets root-token VAULT_TOKEN)"

gateway_password="$(secret_value med-center gateway-secrets postgres-password GATEWAY_DB_PASSWORD)"
keycloak_password="$(secret_value med-center keycloak-secrets postgres-password KEYCLOAK_DB_PASSWORD)"
medical_password="$(secret_value med-center medical-secrets postgres-password MEDICAL_DB_PASSWORD)"
storage_password="$(secret_value med-center storage-secrets postgres-password STORAGE_DB_PASSWORD)"

write_env_file "$secret_file" \
  age-recipient "$age_recipient" \
  backup-s3-endpoint "$rgw_endpoint" \
  s3-access-key "$backup_access" \
  s3-secret-key "$backup_secret" \
  source-s3-endpoint "$rgw_endpoint" \
  source-s3-access-key "$source_access" \
  source-s3-secret-key "$source_secret" \
  gateway-db-user gateway \
  gateway-db-password "$gateway_password" \
  keycloak-db-user keycloak \
  keycloak-db-password "$keycloak_password" \
  medical-db-user medical \
  medical-db-password "$medical_password" \
  storage-db-user storage \
  storage-db-password "$storage_password" \
  vault-address http://vault.med-center.svc.cluster.local:8200 \
  vault-token "$vault_token"

kubectl apply -k "$overlay"
