#!/usr/bin/env bash
set -euo pipefail
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
frontend="$root/layers/buffered/apps/gateway/frontend"
if [[ -f "$frontend/package-lock.json" ]]; then exit 0; fi
docker run --rm --user "$(id -u):$(id -g)" \
  --volume "$frontend:/workspace" --workdir /workspace \
  node:24-alpine npm install --package-lock-only --ignore-scripts --no-audit --no-fund --cache /tmp/npm-cache
