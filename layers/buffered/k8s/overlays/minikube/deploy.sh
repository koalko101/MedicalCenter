#!/usr/bin/env bash
set -euo pipefail
umask 077

overlay="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd -- "$overlay/../../../../.." && pwd)"
source "$repo_root/deploy/lib/k8s-secrets.sh"
load_project_env "$repo_root"

gateway_file="$overlay/secrets/gateway.env"
keycloak_file="$overlay/secrets/keycloak.env"
trap 'cleanup_secret_sources "$gateway_file" "$keycloak_file"' EXIT

gateway_password="$(secret_value med-center gateway-secrets postgres-password GATEWAY_DB_PASSWORD)"
keycloak_password="$(secret_value med-center keycloak-secrets postgres-password KEYCLOAK_DB_PASSWORD)"
keycloak_admin_password="$(secret_value med-center keycloak-secrets admin-password KEYCLOAK_ADMIN_PASSWORD)"
registrar_subject="${REGISTRAR_SUBJECT:-disabled-until-configured}"
if [[ -z "${REGISTRAR_SUBJECT:-}" ]] && kubectl get secret gateway-secrets -n med-center >/dev/null 2>&1; then
  registrar_subject="$(secret_value med-center gateway-secrets registrar-subject)"
fi
if kubectl get secret keycloak-secrets -n med-center >/dev/null 2>&1; then
  keycloak_admin="$(secret_value med-center keycloak-secrets admin-username KEYCLOAK_ADMIN)"
else
  keycloak_admin="${KEYCLOAK_ADMIN:-admin}"
fi

write_env_file "$gateway_file" \
  postgres-username gateway \
  postgres-password "$gateway_password" \
  registrar-subject "$registrar_subject"
write_env_file "$keycloak_file" \
  postgres-username keycloak \
  postgres-password "$keycloak_password" \
  admin-username "$keycloak_admin" \
  admin-password "$keycloak_admin_password"

minikube_ip="$(minikube ip)"
kubectl kustomize "$overlay" \
  | sed "s/__MINIKUBE_IP__/${minikube_ip}/g" \
  | kubectl apply -f -
kubectl rollout restart deployment/gateway -n med-center
