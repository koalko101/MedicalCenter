#!/usr/bin/env bash
set -euo pipefail

keda_version="v2.22.0"
manifest_url="https://github.com/kedacore/keda/releases/download/${keda_version}/keda-${keda_version#v}.yaml"

kubectl apply --server-side -f "$manifest_url"
kubectl wait --for=condition=Established --timeout=180s crd/scaledobjects.keda.sh
kubectl rollout status deployment/keda-operator -n keda --timeout=180s
kubectl rollout status deployment/keda-operator-metrics-apiserver -n keda --timeout=180s
