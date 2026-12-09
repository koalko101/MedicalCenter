#!/usr/bin/env bash
set -euo pipefail
domain="${1:?Usage: configure-keycloak-client.sh example.org}"
command -v jq >/dev/null || { echo 'jq is required.' >&2; exit 1; }
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
source "$root/deploy/lib/kubectl.sh"
if [[ -r "$root/deploy/vps/.env" ]]; then
  # shellcheck disable=SC1091
  source "$root/deploy/vps/.env"
fi
admin_user="${KEYCLOAK_ADMIN:-admin}"
pod="$(kubectl get pod -n med-center -l app=keycloak -o jsonpath='{.items[0].metadata.name}')"
[[ -n "$pod" ]] || { echo 'Keycloak pod not found.' >&2; exit 1; }
echo 'Sign in to the local Keycloak admin CLI; kcadm will prompt for the password.'
kubectl exec -it -n med-center "$pod" -- /opt/keycloak/bin/kcadm.sh config credentials \
  --server http://localhost:8080 --realm master --user "$admin_user"
clients="$(kubectl exec -n med-center "$pod" -- /opt/keycloak/bin/kcadm.sh get clients -r clinic -q clientId=clinic-frontend)"
client_id="$(printf '%s' "$clients" | jq -er '.[0].id')"
kubectl exec -n med-center "$pod" -- /opt/keycloak/bin/kcadm.sh update "clients/$client_id" -r clinic \
  -s "redirectUris=[\"https://${domain}/*\",\"https://www.${domain}/*\"]" \
  -s "webOrigins=[\"https://${domain}\",\"https://www.${domain}\"]"
echo "clinic-frontend now allows https://${domain}/* and https://www.${domain}/*"
