#!/usr/bin/env bash
set -euo pipefail

root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$root"
envfile="$root/deploy/vps/.env"
[[ -r "$envfile" ]] || { echo 'Copy deploy/vps/.env.example to deploy/vps/.env and enter the real settings.' >&2; exit 1; }
set -a
source "$envfile"
set +a
source "$root/deploy/lib/kubectl.sh"

for key in DOMAIN ACME_EMAIL ACME_SERVER; do
  [[ -n "${!key:-}" && "${!key}" != *example.org* ]] || { echo "Set $key in deploy/vps/.env." >&2; exit 1; }
done
[[ "$DOMAIN" =~ ^[A-Za-z0-9.-]+$ && "$DOMAIN" != .* && "$DOMAIN" != *. ]] || { echo 'DOMAIN must be a plain DNS name without a URL, wildcard or path.' >&2; exit 1; }
DOCTOR_CATALOG_SEED_ENABLED="${DOCTOR_CATALOG_SEED_ENABLED:-false}"
[[ "$DOCTOR_CATALOG_SEED_ENABLED" == true || "$DOCTOR_CATALOG_SEED_ENABLED" == false ]] || { echo 'DOCTOR_CATALOG_SEED_ENABLED must be true or false.' >&2; exit 1; }

rendered="$root/deploy/vps/.rendered.yaml"
trap 'rm -f -- "$rendered"' EXIT
kubectl kustomize --load-restrictor LoadRestrictionsNone deploy/k8s/overlays/vps-minikube > "$rendered"
sed -i "s|__DOMAIN__|${DOMAIN}|g; s|__ACME_EMAIL__|${ACME_EMAIL}|g; s|__ACME_SERVER__|${ACME_SERVER}|g; s|__DOCTOR_CATALOG_SEED_ENABLED__|\"${DOCTOR_CATALOG_SEED_ENABLED}\"|g" "$rendered"
if grep -Eq '__DOMAIN__|__ACME_EMAIL__|__ACME_SERVER__|__DOCTOR_CATALOG_SEED_ENABLED__|example\.org' "$rendered"; then
  echo 'Unresolved placeholder remains in rendered manifests.' >&2
  exit 1
fi
kubectl apply --dry-run=client -f "$rendered" >/dev/null
kubectl apply -f "$rendered"
