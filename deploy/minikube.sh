#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"
source "$repo_root/deploy/lib/k8s-secrets.sh"

if [[ ! -f "$repo_root/.env" ]]; then
  printf 'Missing .env. Copy .env.example to .env and set the local demo values first.\n' >&2
  exit 1
fi
load_project_env "$repo_root"
demo_seed_enabled="${DOCTOR_CATALOG_SEED_ENABLED:-false}"
[[ "$demo_seed_enabled" == true || "$demo_seed_enabled" == false ]] || {
  printf 'DOCTOR_CATALOG_SEED_ENABLED must be true or false.\n' >&2
  exit 1
}

for command in docker minikube kubectl openssl age-keygen jq curl; do
  command -v "$command" >/dev/null 2>&1 || {
    printf 'Required command not found: %s\n' "$command" >&2
    exit 1
  }
done

total_memory_mib=$(awk '/MemTotal:/ {print int($2/1024)}' /proc/meminfo)
cpu_count=$(nproc)
minikube_memory_mib=5500
(( total_memory_mib - 2048 < minikube_memory_mib )) && minikube_memory_mib=$((total_memory_mib - 2048))
(( cpu_count > 4 )) && cpu_count=4
(( cpu_count >= 2 && minikube_memory_mib >= 4600 )) || {
  printf 'Need at least 2 CPUs and enough RAM to leave 2 GiB for the host.\n' >&2
  exit 1
}
minikube start --driver=docker --kubernetes-version=v1.36.0 --cpus="$cpu_count" --memory="${minikube_memory_mib}mb" --disk-size=60g
minikube addons enable metrics-server
bash deploy/lib/ensure-frontend-lock.sh
docker compose --profile backup-build build

images=(
  buffered-gateway:1.0.0
  med-center-keycloak:26.8.1-clinic
  med-center-doctor-registry-api:1.0.0
  med-center-sensitive-data-repository:1.0.0
  med-center-backup-agent:1.0.0
)
for image in "${images[@]}"; do
  minikube image load "$image"
done

bash layers/monitoring/k8s/install-keda.sh
bash layers/buffered/k8s/overlays/minikube/deploy.sh
bash layers/medical/k8s/overlays/minikube/deploy.sh
kubectl set env deployment/doctor-registry-api -n med-center APP_DEMO_DATA_ENABLED="$demo_seed_enabled"
bash layers/storage/k8s/overlays/minikube/deploy.sh
bash layers/monitoring/k8s/overlays/minikube/deploy.sh
bash layers/backup/k8s/overlays/minikube/deploy.sh

for deployment in gateway keycloak; do
  kubectl rollout status "deployment/$deployment" -n med-center --timeout=10m
done
kubectl rollout status deployment/doctor-registry-api -n med-center --timeout=10m
kubectl rollout status deployment/sensitive-data-repository -n med-center --timeout=10m
kubectl rollout status deployment/grafana -n monitoring --timeout=10m

minikube_ip="$(minikube ip)"
printf 'Portal:   http://%s:30080\n' "$minikube_ip"
printf 'Keycloak: http://%s:30081\n' "$minikube_ip"
printf 'Backup age identity: %s (copy it offline and restrict access)\n' \
  "${XDG_STATE_HOME:-$HOME/.local/state}/med-center/backup-age.key"
