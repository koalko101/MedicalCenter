# Source this helper from deployment scripts that may run without standalone kubectl.
if command -v kubectl >/dev/null 2>&1; then
  return 0
fi

command -v minikube >/dev/null 2>&1 || {
  echo 'kubectl and minikube are both required.' >&2
  return 1
}

MED_CENTER_KUBECTL_PROFILE="${MINIKUBE_PROFILE:-med-center-vps}"
kubectl() {
  minikube -p "$MED_CENTER_KUBECTL_PROFILE" kubectl -- "$@"
}
