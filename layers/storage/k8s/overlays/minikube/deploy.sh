#!/usr/bin/env bash
set -euo pipefail
umask 077

overlay="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd -- "$overlay/../../../../.." && pwd)"
source "$repo_root/deploy/lib/k8s-secrets.sh"
load_project_env "$repo_root"

kubectl create namespace backup --dry-run=client -o yaml | kubectl apply -f -
if kubectl get secret vault-dev-secrets -n med-center >/dev/null 2>&1; then
  vault_token="$(secret_value med-center vault-dev-secrets root-token VAULT_TOKEN)"
elif kubectl get secret storage-secrets -n med-center >/dev/null 2>&1; then
  vault_token="$(secret_value med-center storage-secrets vault-token VAULT_TOKEN)"
else
  vault_token="$(secret_value med-center vault-dev-secrets root-token VAULT_TOKEN)"
fi
storage_password="$(secret_value med-center storage-secrets postgres-password STORAGE_DB_PASSWORD)"
medical_access="$(secret_value med-center storage-secrets s3-access-key S3_ACCESS_KEY)"
medical_secret="$(secret_value med-center storage-secrets s3-secret-key S3_SECRET_KEY)"
vault_file="$overlay/secrets/vault.env"
storage_file="$overlay/secrets/storage.env"
s3_config_file="$overlay/secrets/s3-config.json"
trap 'cleanup_secret_sources "$vault_file" "$storage_file" "$s3_config_file"' EXIT

write_env_file "$vault_file" root-token "$vault_token"
write_env_file "$storage_file" \
  postgres-username storage \
  postgres-password "$storage_password" \
  vault-token "$vault_token" \
  s3-access-key "$medical_access" \
  s3-secret-key "$medical_secret"
jq -cn --arg access "$medical_access" --arg secret "$medical_secret" \
  '{identities:[{name:"med-center-local",credentials:[{accessKey:$access,secretKey:$secret}],actions:["Admin","Read","Write","List","Tagging"]}]}' \
  > "$s3_config_file"
chmod 600 "$s3_config_file"

minikube_ip="$(minikube ip)"
kubectl kustomize "$overlay" \
  | sed "s/__MINIKUBE_IP__/${minikube_ip}/g" \
  | kubectl apply -f -
kubectl rollout status deployment/seaweedfs -n med-center --timeout=5m
