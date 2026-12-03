#!/usr/bin/env zsh
set -euo pipefail

overlay="${0:A:h}"
minikube_ip="$(minikube ip)"
rook_overlay="$overlay/rook-ceph"
rook_release="v1.21.3"
rook_examples="https://raw.githubusercontent.com/rook/rook/$rook_release/deploy/examples"

kubectl apply -f "$rook_examples/crds.yaml"
kubectl apply -f "$rook_examples/common.yaml" \
  -f "$rook_examples/csi-operator.yaml" \
  -f "$rook_examples/operator.yaml"
kubectl rollout status deployment/rook-ceph-operator -n rook-ceph --timeout=5m
kubectl apply -k "$rook_overlay"
kubectl wait --for=condition=Ready cephcluster/rook-ceph -n rook-ceph --timeout=20m
kubectl wait --for=jsonpath='{.status.phase}'=Ready cephobjectstore/medical -n rook-ceph --timeout=10m
kubectl apply -f "$rook_overlay/bucket-storageclass.yaml"
kubectl create namespace backup --dry-run=client -o yaml | kubectl apply -f -
kubectl apply -f "$rook_overlay/bucket-claims.yaml"
kubectl wait --for=jsonpath='{.status.phase}'=Bound objectbucketclaim/medical-files -n med-center --timeout=10m
kubectl wait --for=jsonpath='{.status.phase}'=Bound objectbucketclaim/medical-backups -n backup --timeout=10m

medical_access="$(kubectl get secret medical-files -n med-center -o jsonpath='{.data.AWS_ACCESS_KEY_ID}' | base64 --decode)"
medical_secret="$(kubectl get secret medical-files -n med-center -o jsonpath='{.data.AWS_SECRET_ACCESS_KEY}' | base64 --decode)"
kubectl create secret generic storage-secrets -n med-center \
  --from-literal=postgres-username="${STORAGE_DB_USER:-storage}" \
  --from-literal=postgres-password="${STORAGE_DB_PASSWORD:-storage_dev_password}" \
  --from-literal=vault-token=dev-storage-root-token \
  --from-literal=s3-access-key="$medical_access" \
  --from-literal=s3-secret-key="$medical_secret" \
  --dry-run=client -o yaml | kubectl apply -f -

kubectl kustomize "$overlay" \
  | sed "s/__MINIKUBE_IP__/${minikube_ip}/g" \
  | kubectl apply -f -
