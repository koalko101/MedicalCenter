#!/usr/bin/env bash
set -euo pipefail
[[ "$EUID" -eq 0 ]] || { echo 'Run this helper with sudo.' >&2; exit 1; }
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
run_user="${SUDO_USER:-}"
[[ -n "$run_user" && "$run_user" != root ]] || { echo 'Run through sudo from the non-root deployment account.' >&2; exit 1; }
user_home="$(getent passwd "$run_user" | cut -d: -f6)"
minikube_bin="$(command -v minikube)"
[[ -n "$user_home" && -n "$minikube_bin" ]] || { echo 'Could not resolve deployment home or Minikube executable.' >&2; exit 1; }
install -m 0755 "$root/deploy/vps/minikube-relay.sh" /usr/local/sbin/med-center-minikube-relay
python3 - "$root" "$run_user" "$user_home" "$minikube_bin" <<'PY'
from pathlib import Path
import sys
root, user, home, binary = map(Path, sys.argv[1:])
# Keep the account name and executable as strings; pathlib is used for safe paths only.
user, home, binary = sys.argv[2:]
units = [
    (root / "deploy/vps/med-center-minikube.service", Path("/etc/systemd/system/med-center-minikube.service")),
    (root / "deploy/vps/minikube-relay@.service", Path("/etc/systemd/system/med-center-minikube-relay@.service")),
]
for source, target in units:
    content = source.read_text(encoding="utf-8")
    content = content.replace("__RUN_USER__", user).replace("__MINIKUBE_HOME__", f"{home}/.minikube").replace("__MINIKUBE_BIN__", binary)
    target.write_text(content, encoding="utf-8")
PY
systemctl daemon-reload
systemctl enable --now med-center-minikube.service
systemctl enable --now med-center-minikube-relay@80.service med-center-minikube-relay@443.service
printf 'Minikube and public relays are enabled for %s.\n' "$run_user"
