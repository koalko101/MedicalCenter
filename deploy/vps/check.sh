#!/usr/bin/env bash
set -euo pipefail
fail=0
for tool in docker minikube helm openssl curl python3 jq socat; do
  command -v "$tool" >/dev/null 2>&1 || { echo "Missing required command: $tool" >&2; fail=1; }
done
[[ "$(uname -s)" == Linux ]] || { echo 'Ubuntu/Debian Linux is required.' >&2; fail=1; }
if command -v docker >/dev/null 2>&1 && ! docker info >/dev/null 2>&1; then echo 'Docker daemon is not reachable.' >&2; fail=1; fi
mem=$(awk '/MemAvailable:/ {print $2}' /proc/meminfo 2>/dev/null || echo 0)
total_mem=$(awk '/MemTotal:/ {print $2}' /proc/meminfo 2>/dev/null || echo 0)
(( mem >= 4000000 )) || { echo 'Less than 4 GiB memory is available; this deployment may not fit.' >&2; fail=1; }
(( total_mem >= 5500000 )) || { echo 'Less than 5.5 GiB total memory is visible to this container; full deployment may not fit.' >&2; fail=1; }
(( $(nproc) >= 1 )) || { echo 'No CPU is visible to this container.' >&2; fail=1; }
if (( $(nproc) < 2 )); then echo 'Warning: only one CPU is visible; image builds and pod startup will be very slow.' >&2; fi
(( fail == 0 )) && echo 'Host checks passed.'
exit "$fail"
