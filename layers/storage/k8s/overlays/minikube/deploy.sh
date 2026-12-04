#!/usr/bin/env bash
set -euo pipefail
umask 077

overlay="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd -- "$overlay/../../../../.." && pwd)"
source "$repo_root/deploy/lib/k8s-secrets.sh"

rook_overlay="$overlay/rook-ceph"
rook_release="v1.21.3"
rook_examples="https://raw.githubusercontent.com/rook/rook/$rook_release/deploy/examples"

kubectl apply -f "$rook_examples/crds.yaml"
kubectl wait --for=condition=Established --timeout=180s \
  crd/cephclusters.ceph.rook.io \
  crd/cephobjectstores.ceph.rook.io \
  crd/objectbucketclaims.objectbucket.io
kubectl apply -f "$rook_examples/common.yaml" \
  -f "$rook_examples/csi-operator.yaml"
kubectl wait --for=condition=Established --timeout=180s \
  crd/operatorconfigs.csi.ceph.io \
  crd/drivers.csi.ceph.io
kubectl apply -f "$rook_examples/operator.yaml"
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
if kubectl get secret vault-dev-secrets -n med-center >/dev/null 2>&1; then
  vault_token="$(secret_value med-center vault-dev-secrets root-token)"
elif kubectl get secret storage-secrets -n med-center >/dev/null 2>&1; then
  vault_token="$(secret_value med-center storage-secrets vault-token)"
else
  vault_token="$(openssl rand -hex 32)"
fi
storage_password="$(secret_value med-center storage-secrets postgres-password)"
vault_file="$overlay/secrets/vault.env"
storage_file="$overlay/secrets/storage.env"
trap 'cleanup_secret_sources "$vault_file" "$storage_file"' EXIT

write_env_file "$vault_file" root-token "$vault_token"
write_env_file "$storage_file" \
  postgres-username storage \
  postgres-password "$storage_password" \
  vault-token "$vault_token" \
  s3-access-key "$medical_access" \
  s3-secret-key "$medical_secret"

minikube_ip="$(minikube ip)"
kubectl kustomize "$overlay" \
  | sed "s/__MINIKUBE_IP__/${minikube_ip}/g" \
  | kubectl apply -f -
