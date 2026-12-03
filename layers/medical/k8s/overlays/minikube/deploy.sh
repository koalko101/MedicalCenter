#!/usr/bin/env bash
set -euo pipefail
umask 077

overlay="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd -- "$overlay/../../../../.." && pwd)"
source "$repo_root/deploy/lib/k8s-secrets.sh"

secret_file="$overlay/secrets/medical.env"
doctor_secret_file="$overlay/secrets/doctor-registry.env"
trap 'cleanup_secret_sources "$secret_file" "$doctor_secret_file"' EXIT

medical_password="$(secret_value med-center medical-secrets postgres-password)"
kubectl rollout status deployment/keycloak -n med-center --timeout=10m
keycloak_pod="$(kubectl get pods -n med-center -l app=keycloak -o jsonpath='{.items[0].metadata.name}')"
client_json="$(kubectl exec -n med-center "$keycloak_pod" -- /bin/sh -ec '
  export KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD"
  exec /opt/keycloak/bin/kcadm.sh get "$1" --no-config \
    --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"
' sh 'http://localhost:8080/admin/realms/clinic/clients?clientId=doctor-registry-api')"
client_id="$(jq -er '.[] | select(.clientId == "doctor-registry-api") | .id' <<< "$client_json")"
client_secret_json="$(kubectl exec -n med-center "$keycloak_pod" -- /bin/sh -ec '
  export KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD"
  exec /opt/keycloak/bin/kcadm.sh get "$1" --no-config \
    --server http://localhost:8080 --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"
' sh "http://localhost:8080/admin/realms/clinic/clients/$client_id/client-secret")"
doctor_client_secret="$(jq -er '.value' <<< "$client_secret_json")"

write_env_file "$secret_file" \
  postgres-username medical \
  postgres-password "$medical_password"
write_env_file "$doctor_secret_file" client-secret "$doctor_client_secret"

minikube_ip="$(minikube ip)"
kubectl kustomize "$overlay" \
  | sed "s/__MINIKUBE_IP__/${minikube_ip}/g" \
  | kubectl apply -f -
