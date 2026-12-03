# Full minikube stack

Each layer has a Kustomize base and overlays:

- `layers/buffered/k8s`: gateway, Keycloak, their PostgreSQL databases, and Valkey.
- `layers/medical/k8s`: trusted-app and its separate PostgreSQL database.
- `layers/storage/k8s`: encrypted record API, PostgreSQL, S3-compatible file
  storage, and Vault-backed card keys.
- `layers/monitoring/k8s`: VictoriaMetrics, VictoriaLogs, Vector, kube-state-metrics, Grafana, and SLI/SLO rules.
- `layers/backup/k8s`: isolated encrypted database/object backups and production Vault snapshots.

## Start the full stack

From the repository root in Linux/zsh, run these four commands:

```zsh
minikube start --kubernetes-version=v1.36.0 --cpus=6 --memory=10240 --disk-size=60g && minikube addons enable metrics-server
docker compose --profile backup-build build
minikube image load buffered-gateway:latest && minikube image load med-center-keycloak:26.8.1-clinic && minikube image load med-center-trusted-app:latest && minikube image load med-center-sensitive-data-repository:latest && minikube image load med-center-backup-agent:latest
zsh layers/monitoring/k8s/install-keda.zsh && zsh layers/buffered/k8s/overlays/minikube/deploy.zsh && zsh layers/medical/k8s/overlays/minikube/deploy.zsh && zsh layers/storage/k8s/overlays/minikube/deploy.zsh && kubectl apply -k layers/monitoring/k8s/overlays/minikube && zsh layers/backup/k8s/overlays/minikube/deploy.zsh
```

KEDA 2.22.0 is installed before the application overlays; the CPU scaler reads
metrics from Metrics Server, which is enabled on Minikube above. KEDA scales the
stateless gateway, trusted-app, and Storage API from 1 to 4 replicas at 70% CPU
request utilization, with a five-minute scale-down stabilization window. Keycloak,
databases, Valkey, Ceph, Vault, and monitoring components remain single-replica
because their current configurations are not clustered for safe horizontal scale.

The first three layers deploy before monitoring/backup. The storage script installs
pinned Rook v1.21.3, a one-node Ceph test cluster, RGW, and separate OBC buckets
and credentials for medical objects and backup artifacts. It needs Internet access
to fetch the pinned Rook manifests and Ceph images. The 10 GiB Minikube profile is
for local development only; the test cluster has one monitor and one data copy.
It is not a redundant or production storage cluster. Rook's test profile consumes
available raw devices inside the disposable Minikube node; never point this profile
at a production Kubernetes cluster.

The buffered, medical, and storage overlays derive the minikube node IP and set the
matching Keycloak issuer before applying manifests. NodePorts expose only
Keycloak (`30081`) and the gateway (`30080`). The trusted-app, PostgreSQL,
Valkey, Storage API, PostgreSQL, Ceph RGW, Vault, VictoriaMetrics, VictoriaLogs, and Grafana Services are internal
ClusterIP Services. For minikube on Linux, open the applications at
`http://$(minikube ip):30080` and `http://$(minikube ip):30081`.

## Internal Grafana panel

Monitoring components live in `layers/monitoring`. Grafana has no public
Ingress, NodePort, or LoadBalancer. To view it from an authorized cluster
operator workstation, run:

```zsh
kubectl port-forward -n monitoring svc/grafana 3000:3000
```

Then browse to `http://localhost:3000`. The minikube-only Grafana password is
`grafana_dev_password`; change it before using the overlay outside local
development. Its Kubernetes Service is internal and has no external route.
The dashboard includes traffic, availability, latency, saturation, and backup
freshness. See [SLI-SLO.md](../../monitoring/SLI-SLO.md) for objectives and
measurement limits. Backup setup and restore instructions are in
[the backup layer guide](../../backup/README.md).

## Other overlays

The `cluster` overlays omit development Secrets. Install KEDA and ensure the
cluster exposes the Kubernetes Metrics API before applying the application
overlays. Create the required Secrets via
your cluster's secret manager, then apply the corresponding layer overlays:

```zsh
zsh layers/monitoring/k8s/install-keda.zsh
kubectl apply -k layers/buffered/k8s/overlays/cluster
kubectl apply -k layers/medical/k8s/overlays/cluster
kubectl apply -k layers/monitoring/k8s/overlays/cluster
```

The medical overlay expects Secret `medical-secrets` in namespace `med-center`
with `postgres-username`, `postgres-password`, and `trusted-app-client-secret`.
The trusted-app secret must match the `trusted-app` confidential client secret
configured in Keycloak. The buffered overlay also expects `gateway-secrets` and
`keycloak-secrets`; monitoring expects `grafana-secrets` with `admin-password`.
