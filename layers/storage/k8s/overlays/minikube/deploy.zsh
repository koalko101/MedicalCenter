#!/usr/bin/env zsh
set -euo pipefail

overlay="${0:A:h}"
minikube_ip="$(minikube ip)"

kubectl kustomize "$overlay" \
  | sed "s/__MINIKUBE_IP__/${minikube_ip}/g" \
  | kubectl apply -f -
