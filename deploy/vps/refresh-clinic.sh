#!/usr/bin/env bash
set -euo pipefail

root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
envfile="$root/deploy/vps/.env"
profile="${MINIKUBE_PROFILE:-med-center-vps}"

[[ -r "$envfile" ]] || { echo 'Copy deploy/vps/.env.example to deploy/vps/.env and set the deployment values.' >&2; exit 1; }
command -v docker >/dev/null 2>&1 || { echo 'Docker is required to build the clinic images.' >&2; exit 1; }
command -v minikube >/dev/null 2>&1 || { echo 'Minikube is required to load images and restart the cluster workloads.' >&2; exit 1; }

set -a
source "$envfile"
set +a

if [[ "${DOCTOR_CATALOG_SEED_ENABLED:-false}" == true ]]; then
  echo 'Demo catalog is enabled; fictional doctors, services, and weekday appointment slots will be available.'
else
  echo 'Demo catalog is disabled; the doctor list remains empty until real doctor profiles are published.'
fi

cd "$root"
docker compose --env-file "$envfile" build gateway doctor-registry-api keycloak

minikube -p "$profile" image load buffered-gateway:1.0.0
minikube -p "$profile" image load med-center-doctor-registry-api:1.0.0
minikube -p "$profile" image load med-center-keycloak:26.8.1-clinic

MINIKUBE_PROFILE="$profile" bash "$root/deploy/vps/apply-manifests.sh"

kube() { minikube -p "$profile" kubectl -- "$@"; }
kube rollout restart deployment/gateway deployment/doctor-registry-api deployment/keycloak -n med-center

for workload in deployment/gateway deployment/doctor-registry-api deployment/keycloak; do
  kube rollout status "$workload" -n med-center --timeout=300s
done

for workload in deployment/grafana deployment/victoria-metrics deployment/vmalert; do
  kube rollout status "$workload" -n monitoring --timeout=300s
done

kube rollout status daemonset/vector -n monitoring --timeout=300s
echo 'Clinic and monitoring workloads are updated.'
