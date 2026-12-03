#!/usr/bin/env bash
set -euo pipefail

secret_value() {
  local namespace="$1" secret_name="$2" key="$3" encoded
  if kubectl get secret "$secret_name" -n "$namespace" >/dev/null 2>&1; then
    encoded="$(kubectl get secret "$secret_name" -n "$namespace" -o "jsonpath={.data.${key}}")"
    if [[ -z "$encoded" ]]; then
      printf 'Secret %s/%s exists but key %s is empty or missing\n' "$namespace" "$secret_name" "$key" >&2
      return 1
    fi
    printf '%s' "$encoded" | base64 --decode
  else
    openssl rand -hex 32
  fi
}

write_env_file() {
  local output="$1" key value
  shift
  install -d -m 700 "$(dirname "$output")"
  umask 077
  : > "$output"
  while (( $# )); do
    key="$1"
    value="$2"
    shift 2
    printf '%s=%s\n' "$key" "$value" >> "$output"
  done
  chmod 600 "$output"
}

cleanup_secret_sources() {
  local source
  for source in "$@"; do
    rm -f -- "$source"
    rmdir -- "$(dirname "$source")" 2>/dev/null || true
  done
}
