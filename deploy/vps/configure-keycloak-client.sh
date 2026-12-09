#!/usr/bin/env bash
set -euo pipefail
command -v jq >/dev/null || { echo 'jq is required.' >&2; exit 1; }
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
source "$root/deploy/lib/kubectl.sh"
if [[ -r "$root/deploy/vps/.env" ]]; then
  # shellcheck disable=SC1091
  source "$root/deploy/vps/.env"
fi
domain="${1:-${DOMAIN:-}}"
[[ -n "$domain" ]] || { echo 'Set DOMAIN in deploy/vps/.env or pass the domain as the first argument.' >&2; exit 1; }
[[ "$domain" =~ ^[A-Za-z0-9.-]+$ && "$domain" != .* && "$domain" != *. ]] || { echo 'DOMAIN must be a plain DNS name without a URL, wildcard or path.' >&2; exit 1; }
admin_user="${KEYCLOAK_ADMIN:-admin}"
pod="$(kubectl get pod -n med-center -l app=keycloak -o jsonpath='{.items[0].metadata.name}')"
[[ -n "$pod" ]] || { echo 'Keycloak pod not found.' >&2; exit 1; }
echo 'Sign in to the local Keycloak admin CLI; kcadm will prompt for the password.'
kubectl exec -it -n med-center "$pod" -- /opt/keycloak/bin/kcadm.sh config credentials \
  --server http://localhost:8080 --realm master --user "$admin_user"
kubectl exec -n med-center "$pod" -- /opt/keycloak/bin/kcadm.sh update realms/clinic \
  -s registrationAllowed=true \
  -s registrationEmailAsUsername=true \
  -s loginWithEmailAllowed=true \
  -s 'defaultRoles=["USER"]'
clients="$(kubectl exec -n med-center "$pod" -- /opt/keycloak/bin/kcadm.sh get clients -r clinic -q clientId=clinic-frontend)"
client_id="$(printf '%s' "$clients" | jq -er '.[0].id')"
kubectl exec -n med-center "$pod" -- /opt/keycloak/bin/kcadm.sh update "clients/$client_id" -r clinic \
  -s "redirectUris=[\"https://${domain}/*\",\"https://www.${domain}/*\"]" \
  -s "webOrigins=[\"https://${domain}\",\"https://www.${domain}\"]"
echo "clinic-frontend now allows https://${domain}/* and https://www.${domain}/*"
echo 'Self-registration is enabled; new accounts receive the USER role.'
