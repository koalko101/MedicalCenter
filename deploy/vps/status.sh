#!/usr/bin/env bash
set -uo pipefail

root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
# shellcheck source=../lib/kubectl.sh
source "$root/deploy/lib/kubectl.sh"

section() { printf '\n=== %s ===\n' "$1"; }
run() {
  "$@"
  local status=$?
  if ((status != 0)); then
    printf 'Command failed (exit %s):' "$status"
    printf ' %q' "$@"
    printf '\n'
  fi
  return 0
}

section 'Minikube profile and node'
run minikube status -p "${MINIKUBE_PROFILE:-med-center-vps}"
run kubectl get nodes -o wide

section 'Workloads and storage'
run kubectl get pods,pvc -A -o wide
run kubectl get deployments -A

section 'Vault state'
run kubectl exec -n med-center vault-0 -- vault status

section 'Storage API readiness'
run kubectl get pods -n med-center -l app=sensitive-data-repository
run kubectl get events -n med-center --sort-by=.lastTimestamp

section 'Public certificate and routing'
run kubectl get certificate,challenge,order -n med-center
run kubectl get gateway,httproute -n med-center

section 'Ingress relay services'
if command -v systemctl >/dev/null 2>&1; then
  run systemctl --no-pager --full status med-center-minikube.service
  run systemctl --no-pager --full status med-center-minikube-relay@80.service
  run systemctl --no-pager --full status med-center-minikube-relay@443.service
else
  printf 'systemctl is unavailable; run this report on the VPS host to inspect relays.\n'
fi

section 'Recent Storage API logs (last 80 lines)'
run kubectl logs -n med-center deployment/sensitive-data-repository --all-pods=true --tail=80
