#!/usr/bin/env bash
set -euo pipefail
umask 077
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
envfile="${1:-$root/deploy/vps/.env}"
[[ -r "$envfile" ]] || { echo "Missing $envfile; copy .env.example and set the real values." >&2; exit 1; }
# shellcheck disable=SC1090
set -a
source "$envfile"
set +a
source "$root/deploy/lib/kubectl.sh"
for key in DOMAIN GATEWAY_DB_PASSWORD KEYCLOAK_DB_PASSWORD MEDICAL_DB_PASSWORD STORAGE_DB_PASSWORD KEYCLOAK_ADMIN_PASSWORD GRAFANA_ADMIN_PASSWORD DOCTOR_REGISTRY_CLIENT_SECRET STORAGE_VAULT_TOKEN BACKUP_VAULT_TOKEN STORAGE_S3_ACCESS_KEY STORAGE_S3_SECRET_KEY BACKUP_S3_ACCESS_KEY BACKUP_S3_SECRET_KEY BACKUP_AGE_RECIPIENT; do
  val="${!key:-}"
  [[ -n "$val" && "$val" != replace-* && "$val" != *example.org* && "$val" != *replace_with* ]] || { echo "Set a real value for $key in $envfile." >&2; exit 1; }
done
secure="${XDG_STATE_HOME:-$HOME/.local/state}/med-center-vps"
install -d -m 700 "$secure"
tmp="$(mktemp -d "$secure/.secrets.XXXXXX")"
trap 'rm -rf -- "$tmp"' EXIT
envfile_write() { local path="$1"; shift; : > "$path"; while (($#)); do printf '%s=%s\n' "$1" "${!2}" >> "$path"; shift 2; done; chmod 600 "$path"; }
apply_secret() {
  local ns="$1" name="$2" file="$3"
  kubectl create namespace "$ns" --dry-run=client -o yaml | kubectl apply -f - >/dev/null
  kubectl create secret generic "$name" -n "$ns" --from-env-file="$file" --dry-run=client -o yaml | kubectl apply -f - >/dev/null
}
GATEWAY_DB_USER=gateway
KEYCLOAK_DB_USER=keycloak
MEDICAL_DB_USER=medical
STORAGE_DB_USER=storage
S3_ENDPOINT=http://seaweedfs.med-center.svc.cluster.local:8333
VAULT_ADDR=http://vault.med-center.svc.cluster.local:8200
envfile_write "$tmp/gateway.env" postgres-username GATEWAY_DB_USER postgres-password GATEWAY_DB_PASSWORD
envfile_write "$tmp/keycloak.env" postgres-username KEYCLOAK_DB_USER postgres-password KEYCLOAK_DB_PASSWORD admin-username KEYCLOAK_ADMIN admin-password KEYCLOAK_ADMIN_PASSWORD
envfile_write "$tmp/medical.env" postgres-username MEDICAL_DB_USER postgres-password MEDICAL_DB_PASSWORD
envfile_write "$tmp/storage.env" postgres-username STORAGE_DB_USER postgres-password STORAGE_DB_PASSWORD vault-token STORAGE_VAULT_TOKEN s3-access-key STORAGE_S3_ACCESS_KEY s3-secret-key STORAGE_S3_SECRET_KEY
envfile_write "$tmp/doctor.env" client-secret DOCTOR_REGISTRY_CLIENT_SECRET
envfile_write "$tmp/grafana.env" admin-password GRAFANA_ADMIN_PASSWORD
envfile_write "$tmp/backup.env" age-recipient BACKUP_AGE_RECIPIENT backup-s3-endpoint S3_ENDPOINT s3-access-key BACKUP_S3_ACCESS_KEY s3-secret-key BACKUP_S3_SECRET_KEY source-s3-endpoint S3_ENDPOINT source-s3-access-key STORAGE_S3_ACCESS_KEY source-s3-secret-key STORAGE_S3_SECRET_KEY vault-address VAULT_ADDR vault-token BACKUP_VAULT_TOKEN gateway-db-user GATEWAY_DB_USER gateway-db-password GATEWAY_DB_PASSWORD keycloak-db-user KEYCLOAK_DB_USER keycloak-db-password KEYCLOAK_DB_PASSWORD medical-db-user MEDICAL_DB_USER medical-db-password MEDICAL_DB_PASSWORD storage-db-user STORAGE_DB_USER storage-db-password STORAGE_DB_PASSWORD
apply_secret med-center gateway-secrets "$tmp/gateway.env"
apply_secret med-center keycloak-secrets "$tmp/keycloak.env"
apply_secret med-center medical-secrets "$tmp/medical.env"
apply_secret med-center storage-secrets "$tmp/storage.env"
apply_secret med-center doctor-registry-secrets "$tmp/doctor.env"
apply_secret monitoring grafana-secrets "$tmp/grafana.env"
apply_secret backup backup-secrets "$tmp/backup.env"
python3 - "$tmp/s3-config.json" <<'PY'
import json, os, sys
doc = {"identities": [
  {"name":"storage", "credentials":[{"accessKey":os.environ["STORAGE_S3_ACCESS_KEY"], "secretKey":os.environ["STORAGE_S3_SECRET_KEY"]}], "actions":["Read:medical-files","Write:medical-files","List:medical-files","Tagging:medical-files"]},
  {"name":"backup", "credentials":[{"accessKey":os.environ["BACKUP_S3_ACCESS_KEY"], "secretKey":os.environ["BACKUP_S3_SECRET_KEY"]}], "actions":["Admin:medical-backups"]}
]}
with open(sys.argv[1], "w", encoding="utf-8") as f: json.dump(doc, f)
PY
chmod 600 "$tmp/s3-config.json"
kubectl create secret generic seaweedfs-config -n med-center --from-file=s3-config.json="$tmp/s3-config.json" --dry-run=client -o yaml | kubectl apply -f - >/dev/null
if kubectl get deployment seaweedfs -n med-center >/dev/null 2>&1; then
  kubectl rollout restart deployment/seaweedfs -n med-center >/dev/null
fi
if kubectl get deployment sensitive-data-repository -n med-center >/dev/null 2>&1; then
  kubectl rollout restart deployment/sensitive-data-repository -n med-center >/dev/null
fi
if [[ "$STORAGE_VAULT_TOKEN" != bootstrap-pending && "$BACKUP_VAULT_TOKEN" != bootstrap-pending ]]; then
  kubectl patch cronjob medical-backup -n backup --type merge -p '{"spec":{"suspend":false}}' >/dev/null 2>&1 || true
fi
echo 'Kubernetes secrets updated from protected temporary files.'
