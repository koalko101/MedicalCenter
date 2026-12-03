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

kubectl apply --server-side -f \
  "https://github.com/kubernetes-sigs/gateway-api/releases/download/${gateway_api_version}/standard-install.yaml"

helm upgrade --install eg oci://docker.io/envoyproxy/gateway-helm \
  --version "$envoy_gateway_version" \
  --namespace envoy-gateway-system \
  --create-namespace

helm upgrade --install cert-manager oci://quay.io/jetstack/charts/cert-manager \
  --version "$cert_manager_version" \
  --namespace cert-manager \
  --create-namespace \
  --set crds.enabled=true \
  --set config.gatewayAPI.enabled=true

for namespace in envoy-gateway-system cert-manager; do
  while IFS= read -r deployment; do
    kubectl rollout status "$deployment" -n "$namespace" --timeout=5m
  done < <(kubectl get deployments -n "$namespace" -o name)
done
