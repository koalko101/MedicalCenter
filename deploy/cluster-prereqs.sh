#!/usr/bin/env bash
set -euo pipefail

for command in kubectl helm; do
  command -v "$command" >/dev/null 2>&1 || {
    printf 'Required command not found: %s\n' "$command" >&2
    exit 1
  }
done

gateway_api_version="v1.7.0"
envoy_gateway_version="v1.10.0"
cert_manager_version="v1.21.3"

repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
envoy_values=(--skip-crds --version "$envoy_gateway_version" --namespace envoy-gateway-system --create-namespace)
cert_manager_values=(--version "$cert_manager_version" --namespace cert-manager --create-namespace --set crds.enabled=true --set config.gatewayAPI.enabled=true)
if [[ "${MED_CENTER_DEPLOY_PROFILE:-}" == "vps-minikube" ]]; then
  envoy_values+=(--values "$repo_root/deploy/vps/envoy-gateway-values.yaml")
  cert_manager_values+=(--values "$repo_root/deploy/vps/cert-manager-values.yaml")
fi

kubectl apply --server-side -f \
  "https://github.com/kubernetes-sigs/gateway-api/releases/download/${gateway_api_version}/standard-install.yaml"

# The standard Gateway API CRDs are installed separately above. Install only
# Envoy Gateway's CRDs here; --skip-crds on the main chart skips both sets.
helm template eg-crds oci://docker.io/envoyproxy/gateway-crds-helm \
  --version "$envoy_gateway_version" \
  --set crds.gatewayAPI.enabled=false \
  --set crds.envoyGateway.enabled=true \
  | kubectl apply --server-side -f -

helm upgrade --install eg oci://docker.io/envoyproxy/gateway-helm \
  "${envoy_values[@]}"

helm upgrade --install cert-manager oci://quay.io/jetstack/charts/cert-manager \
  "${cert_manager_values[@]}"

for namespace in envoy-gateway-system cert-manager; do
  while IFS= read -r deployment; do
    kubectl rollout status "$deployment" -n "$namespace" --timeout=5m
  done < <(kubectl get deployments -n "$namespace" -o name)
done
