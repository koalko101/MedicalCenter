#!/bin/sh
set -eu

: "${AGE_RECIPIENT:?AGE_RECIPIENT is required}"
: "${BACKUP_S3_ENDPOINT:?BACKUP_S3_ENDPOINT is required}"
: "${BACKUP_S3_ACCESS_KEY:?BACKUP_S3_ACCESS_KEY is required}"
: "${BACKUP_S3_SECRET_KEY:?BACKUP_S3_SECRET_KEY is required}"
: "${SOURCE_S3_ENDPOINT:?SOURCE_S3_ENDPOINT is required}"
: "${SOURCE_S3_ACCESS_KEY:?SOURCE_S3_ACCESS_KEY is required}"
: "${SOURCE_S3_SECRET_KEY:?SOURCE_S3_SECRET_KEY is required}"

timestamp=$(date -u +%Y%m%dT%H%M%SZ)
timestamp_epoch=$(date -u +%s)
export AWS_ACCESS_KEY_ID="$BACKUP_S3_ACCESS_KEY"
export AWS_SECRET_ACCESS_KEY="$BACKUP_S3_SECRET_KEY"
export AWS_DEFAULT_REGION=us-east-1
export RCLONE_CONFIG=/tmp/rclone.conf

push_metric() {
  metric_name=$1 metric_value=$2
  printf '%s{job="medical-backup"} %s\n' "$metric_name" "$metric_value" \
    | curl --silent --show-error --fail --data-binary @- "${VICTORIA_METRICS_IMPORT_URL:-http://victoria-metrics.monitoring.svc.cluster.local:8428/api/v1/import/prometheus}" >/dev/null || true
}
push_metric backup_last_attempt_timestamp_seconds "$timestamp_epoch"
trap 'result=$?; if [ "$result" -eq 0 ]; then push_metric backup_last_success_timestamp_seconds "$(date -u +%s)"; else push_metric backup_last_failure_timestamp_seconds "$(date -u +%s)"; fi; exit "$result"' EXIT

ensure_bucket() {
  endpoint=$1 bucket=$2 access_key=$3 secret_key=$4
  AWS_ACCESS_KEY_ID="$access_key" AWS_SECRET_ACCESS_KEY="$secret_key" \
    aws --endpoint-url "$endpoint" s3api head-bucket --bucket "$bucket" 2>/dev/null || \
    AWS_ACCESS_KEY_ID="$access_key" AWS_SECRET_ACCESS_KEY="$secret_key" \
      aws --endpoint-url "$endpoint" s3api create-bucket --bucket "$bucket"
}
ensure_bucket "$SOURCE_S3_ENDPOINT" medical-files "$SOURCE_S3_ACCESS_KEY" "$SOURCE_S3_SECRET_KEY"
ensure_bucket "$BACKUP_S3_ENDPOINT" medical-backups "$BACKUP_S3_ACCESS_KEY" "$BACKUP_S3_SECRET_KEY"

if [ "${SET_BACKUP_RETENTION:-false}" = "true" ]; then
  cat > /tmp/backup-lifecycle.json <<'EOF'
{"Rules":[{"ID":"expire-encrypted-backups-after-90-days","Status":"Enabled","Filter":{"Prefix":""},"Expiration":{"Days":90}}]}
EOF
  aws --endpoint-url "$BACKUP_S3_ENDPOINT" s3api put-bucket-lifecycle-configuration \
    --bucket medical-backups --lifecycle-configuration file:///tmp/backup-lifecycle.json >/dev/null
fi

backup_database() {
  name=$1 host=$2 database=$3 username=$4 password=$5
  export PGPASSWORD="$password"
  pg_dump --host="$host" --username="$username" --dbname="$database" --format=custom --no-owner \
    | age --recipient "$AGE_RECIPIENT" \
    | aws --endpoint-url "$BACKUP_S3_ENDPOINT" s3 cp - "s3://medical-backups/postgres/${name}/${timestamp}.dump.age" \
        --only-show-errors
  unset PGPASSWORD
}

backup_database gateway "$GATEWAY_DB_HOST" "$GATEWAY_DB_NAME" "$GATEWAY_DB_USER" "$GATEWAY_DB_PASSWORD"
backup_database keycloak "$KEYCLOAK_DB_HOST" "$KEYCLOAK_DB_NAME" "$KEYCLOAK_DB_USER" "$KEYCLOAK_DB_PASSWORD"
backup_database medical "$MEDICAL_DB_HOST" "$MEDICAL_DB_NAME" "$MEDICAL_DB_USER" "$MEDICAL_DB_PASSWORD"
backup_database storage "$STORAGE_DB_HOST" "$STORAGE_DB_NAME" "$STORAGE_DB_USER" "$STORAGE_DB_PASSWORD"

if [ "${ENABLE_VAULT_SNAPSHOT:-true}" = "true" ]; then
  : "${VAULT_ADDR:?VAULT_ADDR is required when Vault snapshots are enabled}"
  : "${VAULT_TOKEN:?VAULT_TOKEN is required when Vault snapshots are enabled}"
  curl --silent --show-error --fail --header "X-Vault-Token: $VAULT_TOKEN" \
    "$VAULT_ADDR/v1/sys/storage/raft/snapshot" \
    | age --recipient "$AGE_RECIPIENT" \
    | aws --endpoint-url "$BACKUP_S3_ENDPOINT" s3 cp - "s3://medical-backups/vault/${timestamp}.raft.age" \
        --only-show-errors
fi

# Medical file objects are already encrypted by the storage application. Copy them as opaque objects.
rclone config create medical-source s3 provider Other env_auth false \
  access_key_id "$SOURCE_S3_ACCESS_KEY" secret_access_key "$SOURCE_S3_SECRET_KEY" \
  endpoint "$SOURCE_S3_ENDPOINT" >/dev/null
rclone config create backup-target s3 provider Other env_auth false \
  access_key_id "$BACKUP_S3_ACCESS_KEY" secret_access_key "$BACKUP_S3_SECRET_KEY" \
  endpoint "$BACKUP_S3_ENDPOINT" >/dev/null
rclone mkdir backup-target:medical-backups/objects >/dev/null
rclone copy medical-source:medical-files backup-target:medical-backups/objects --ignore-existing --immutable --log-level INFO

printf '%s\n' "$timestamp" > /tmp/backup-completed-at
aws --endpoint-url "$BACKUP_S3_ENDPOINT" s3 cp /tmp/backup-completed-at \
  "s3://medical-backups/status/last-success.txt" --only-show-errors
