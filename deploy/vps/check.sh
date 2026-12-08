#!/usr/bin/env bash
set -euo pipefail
fail=0
for tool in docker minikube kubectl helm mvn java openssl age age-keygen curl jq socat; do
  command -v "$tool" >/dev/null 2>&1 || { echo "Missing required command: $tool" >&2; fail=1; }
done
[[ "$(uname -s)" == Linux ]] || { echo 'Ubuntu/Debian Linux is required.' >&2; fail=1; }
if command -v docker >/dev/null 2>&1 && ! docker info >/dev/null 2>&1; then echo 'Docker daemon is not reachable.' >&2; fail=1; fi
if command -v java >/dev/null 2>&1; then
  major=$(java -version 2>&1 | sed -n '1s/.*version "\([0-9]*\).*/\1/p')
  [[ "$major" == 21 ]] || { echo "Java 21 is required, found ${major:-unknown}." >&2; fail=1; }
fi
mem=$(awk '/MemAvailable:/ {print $2}' /proc/meminfo 2>/dev/null || echo 0)
total_mem=$(awk '/MemTotal:/ {print $2}' /proc/meminfo 2>/dev/null || echo 0)
(( mem >= 6500000 )) || { echo 'Need 6.5 GiB MemAvailable for Minikube plus host reserve.' >&2; fail=1; }
(( total_mem >= 7600000 )) || { echo 'A VPS with at least 8 GiB RAM is required.' >&2; fail=1; }
(( $(nproc) >= 4 )) || { echo 'A VPS with at least 4 CPUs is required.' >&2; fail=1; }
disk=$(df -Pk . | awk 'NR==2 {print $4}')
(( disk >= 60000000 )) || { echo 'Need at least 60 GB free disk.' >&2; fail=1; }
(( fail == 0 )) && echo 'Host checks passed.'
exit "$fail"
