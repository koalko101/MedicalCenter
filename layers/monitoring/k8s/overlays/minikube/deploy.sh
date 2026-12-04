#!/usr/bin/env bash
set -euo pipefail
umask 077

overlay="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd -- "$overlay/../../../../.." && pwd)"
source "$repo_root/deploy/lib/k8s-secrets.sh"
load_project_env "$repo_root"

secret_file="$overlay/secrets/grafana.env"
trap 'cleanup_secret_sources "$secret_file"' EXIT

grafana_password="$(secret_value monitoring grafana-secrets admin-password GRAFANA_ADMIN_PASSWORD)"
write_env_file "$secret_file" admin-password "$grafana_password"
kubectl apply -k "$overlay"
