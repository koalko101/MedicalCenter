#!/usr/bin/env bash
set -euo pipefail
port="${1:?Usage: minikube-relay.sh 80|443}"
case "$port" in 80) node_port=30080;; 443) node_port=30443;; *) echo 'Only 80 and 443 are supported.' >&2; exit 2;; esac
node_ip="$(minikube -p med-center-vps ip)"
exec socat "TCP-LISTEN:${port},reuseaddr,fork" "TCP:${node_ip}:${node_port}"
