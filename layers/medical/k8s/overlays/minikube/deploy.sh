#!/usr/bin/env bash
set -euo pipefail
umask 077

overlay="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd -- "$overlay/../../../../.." && pwd)"
source "$repo_root/deploy/lib/k8s-secrets.sh"
load_project_env "$repo_root"

command -v curl >/dev/null 2>&1 || {
  printf 'curl is required to read Keycloak client credentials during Minikube deployment\n' >&2
  exit 1
}

secret_file="$overlay/secrets/medical.env"
doctor_secret_file="$overlay/secrets/doctor-registry.env"
trap 'cleanup_secret_sources "$secret_file" "$doctor_secret_file"' EXIT

medical_password="$(secret_value med-center medical-secrets postgres-password MEDICAL_DB_PASSWORD)"
kubectl rollout status deployment/keycloak -n med-center --timeout=10m
keycloak_admin="$(secret_value med-center keycloak-secrets admin-username KEYCLOAK_ADMIN)"
keycloak_admin_password="$(secret_value med-center keycloak-secrets admin-password KEYCLOAK_ADMIN_PASSWORD)"
keycloak_url="http://$(minikube ip):30081"
admin_token="$(curl --fail --silent --show-error --retry 15 --retry-all-errors --retry-delay 2 \
  --user-agent med-center-minikube-deploy \
  --data-urlencode grant_type=password \
  --data-urlencode client_id=admin-cli \
  --data-urlencode "username=$keycloak_admin" \
  --data-urlencode "password=$keycloak_admin_password" \
  "$keycloak_url/realms/master/protocol/openid-connect/token" | jq -er '.access_token')"
client_id="$(curl --fail --silent --show-error \
  -H "Authorization: Bearer $admin_token" \
  "$keycloak_url/admin/realms/clinic/clients?clientId=doctor-registry-api" \
  | jq -er '.[] | select(.clientId == "doctor-registry-api") | .id')"
if [[ -n "${DOCTOR_REGISTRY_CLIENT_SECRET:-}" ]]; then
  secret_payload="$(jq -cn --arg value "$DOCTOR_REGISTRY_CLIENT_SECRET" '{value:$value}')"
  curl --fail --silent --show-error -X PUT \
    -H "Authorization: Bearer $admin_token" \
    -H 'Content-Type: application/json' \
    --data "$secret_payload" \
    "$keycloak_url/admin/realms/clinic/clients/$client_id/client-secret"
  doctor_client_secret="$DOCTOR_REGISTRY_CLIENT_SECRET"
else
  doctor_client_secret="$(curl --fail --silent --show-error \
    -H "Authorization: Bearer $admin_token" \
    "$keycloak_url/admin/realms/clinic/clients/$client_id/client-secret" \
    | jq -er '.value')"
fi

write_env_file "$secret_file" \
  postgres-username medical \
  postgres-password "$medical_password"
write_env_file "$doctor_secret_file" client-secret "$doctor_client_secret"

minikube_ip="$(minikube ip)"
kubectl kustomize "$overlay" \
  | sed "s/__MINIKUBE_IP__/${minikube_ip}/g" \
  | kubectl apply -f -
