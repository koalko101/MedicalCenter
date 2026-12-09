#!/usr/bin/env bash
set -euo pipefail
domain="${1:?Usage: healthcheck.sh example.org}"
for endpoint in "site|https://${domain}/appointments" "www|https://www.${domain}/appointments" "api|https://api.${domain}/api/v1/doctors"; do
  host="${endpoint%%|*}" url="${endpoint#*|}"
  printf '%-8s ' "$host"
  curl --silent --show-error --fail --output /dev/null --write-out 'HTTP %{http_code}; TLS %{ssl_verify_result}\n' "$url"
done
curl --silent --show-error --fail "https://auth.${domain}/realms/clinic/.well-known/openid-configuration" \
  | jq -e --arg issuer "https://auth.${domain}/realms/clinic" '.issuer == $issuer' >/dev/null
echo 'Public site, API host, Keycloak TLS and OIDC issuer checks passed.'
