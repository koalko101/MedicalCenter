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

for command in docker minikube kubectl openssl age-keygen jq curl; do
  command -v "$command" >/dev/null 2>&1 || {
    printf 'Required command not found: %s\n' "$command" >&2
    exit 1
  }
done

minikube start --kubernetes-version=v1.36.0 --cpus=6 --memory=10240 --disk-size=60g
minikube addons enable metrics-server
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
