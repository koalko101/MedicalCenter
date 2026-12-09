#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"
envfile="$root/deploy/vps/.env"
[[ -r "$envfile" ]] || { echo 'Copy deploy/vps/.env.example to deploy/vps/.env and enter the real settings.' >&2; exit 1; }
set -a
source "$envfile"
set +a
profile="${MINIKUBE_PROFILE:-med-center-vps}"
if ! command -v kubectl >/dev/null 2>&1; then
  kubectl() { minikube -p "${MINIKUBE_PROFILE:-med-center-vps}" kubectl -- "$@"; }
  export -f kubectl
fi
bash deploy/vps/check.sh
for key in DOMAIN ACME_EMAIL ACME_SERVER; do
  [[ -n "${!key:-}" && "${!key}" != *example.org* ]] || { echo "Set $key in deploy/vps/.env." >&2; exit 1; }
done
[[ "$DOMAIN" =~ ^[A-Za-z0-9.-]+$ && "$DOMAIN" != .* && "$DOMAIN" != *. ]] || { echo 'DOMAIN must be a plain DNS name without a URL, wildcard or path.' >&2; exit 1; }
[[ "$ACME_EMAIL" =~ ^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$ ]] || { echo 'ACME_EMAIL is not a valid email address.' >&2; exit 1; }
[[ "$ACME_SERVER" == https://acme-staging-v02.api.letsencrypt.org/directory || "$ACME_SERVER" == https://acme-v02.api.letsencrypt.org/directory ]] || { echo 'ACME_SERVER must be the Let’s Encrypt staging or production directory.' >&2; exit 1; }
[[ "${VITE_KEYCLOAK_URL:-}" == "https://auth.${DOMAIN}" ]] || { echo 'VITE_KEYCLOAK_URL must be https://auth.${DOMAIN}.' >&2; exit 1; }
DOCTOR_CATALOG_SEED_ENABLED="${DOCTOR_CATALOG_SEED_ENABLED:-false}"
[[ "$DOCTOR_CATALOG_SEED_ENABLED" == true || "$DOCTOR_CATALOG_SEED_ENABLED" == false ]] || { echo 'DOCTOR_CATALOG_SEED_ENABLED must be true or false.' >&2; exit 1; }
[[ "${BACKUP_AGE_RECIPIENT:-}" == age1* ]] || { echo 'Set BACKUP_AGE_RECIPIENT to an age public recipient generated offline.' >&2; exit 1; }

total_memory_mib=$(awk '/MemTotal:/ {print int($2/1024)}' /proc/meminfo)
cpu_count="${MINIKUBE_CPUS:-$(nproc)}"
(( cpu_count > 4 )) && cpu_count=4
memory_mib="${MINIKUBE_MEMORY_MIB:-$((total_memory_mib - 1800))}"
(( memory_mib > 5500 )) && memory_mib=5500
disk_size="${MINIKUBE_DISK_SIZE:-40g}"
start_args=(-p "$profile" --driver=docker --container-runtime=containerd --cni=bridge --cpus="$cpu_count" --memory="${memory_mib}mb" --disk-size="$disk_size")
if [[ "${MINIKUBE_FORCE:-false}" == true ]]; then start_args+=(--force); fi
minikube start "${start_args[@]}"
kubectl wait --for=condition=Ready nodes --all --timeout=180s
minikube addons enable metrics-server -p "$profile"
# Dockerfiles build the Java applications with Maven; host Java/Maven are not needed.
bash deploy/lib/ensure-frontend-lock.sh
docker compose --parallel 1 --env-file "$envfile" --profile backup-build build
for image in buffered-gateway:1.0.0 med-center-keycloak:26.8.1-clinic med-center-doctor-registry-api:1.0.0 med-center-sensitive-data-repository:1.0.0 med-center-backup-agent:1.0.0; do
  minikube -p "$profile" image load "$image"
done
MED_CENTER_DEPLOY_PROFILE=vps-minikube bash deploy/cluster-prereqs.sh
bash layers/monitoring/k8s/install-keda.sh
bash deploy/vps/bootstrap-secrets.sh "$envfile"

rendered="$root/deploy/vps/.rendered.yaml"
trap 'rm -f -- "$rendered"' EXIT
kubectl kustomize --load-restrictor LoadRestrictionsNone deploy/k8s/overlays/vps-minikube > "$rendered"
sed -i "s|__DOMAIN__|${DOMAIN}|g; s|__ACME_EMAIL__|${ACME_EMAIL}|g; s|__ACME_SERVER__|${ACME_SERVER}|g; s|__DOCTOR_CATALOG_SEED_ENABLED__|\"${DOCTOR_CATALOG_SEED_ENABLED}\"|g" "$rendered"
if grep -Eq '__DOMAIN__|__ACME_EMAIL__|__ACME_SERVER__|__DOCTOR_CATALOG_SEED_ENABLED__|example\.org' "$rendered"; then echo 'Unresolved placeholder remains in rendered manifests.' >&2; exit 1; fi
kubectl apply --dry-run=client -f "$rendered" >/dev/null
kubectl apply -f "$rendered"
# Image tags stay stable between builds, so applying manifests alone does not
# make Kubernetes replace pods with the newly loaded Minikube images. Restart
# one memory-heavy workload at a time and wait before moving to the next one.
for deployment in keycloak gateway doctor-registry-api; do
  kubectl rollout restart "deployment/$deployment" -n med-center
  kubectl rollout status "deployment/$deployment" -n med-center --timeout=12m
done
for ns in med-center backup monitoring; do
  while IFS= read -r deployment; do
    if [[ "$ns/$deployment" == "med-center/deployment.apps/sensitive-data-repository" ]]; then
      echo 'Storage API waits for Vault initialization and unseal; finish the Vault section in deploy/vps/README.md, then rerun bootstrap-secrets.sh.'
      continue
    fi
    kubectl rollout status "$deployment" -n "$ns" --timeout=12m
  done < <(kubectl get deployments -n "$ns" -o name)
done
printf 'Manifests applied. Complete Vault bootstrap and public ingress checks described in deploy/vps/README.md.\n'
