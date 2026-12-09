# Monitoring layer

This layer owns service health and observability. It deploys VictoriaMetrics
scraping Spring Actuator, Keycloak, and kube-state-metrics, Vector
collecting Kubernetes pod logs, VictoriaLogs storing them, and Grafana with both
data sources provisioned.

All monitoring Services are `ClusterIP`; there is no Ingress, NodePort, or
LoadBalancer. In the VPS overlay, only Grafana is exposed through the public
Gateway at `https://monitor.<domain>` and requires its configured admin login.
VictoriaMetrics and VictoriaLogs stay private and are queried through Grafana.
A cluster operator can still open Grafana locally with
`kubectl port-forward -n monitoring svc/grafana 3000:3000`.
The Minikube overlay reads `GRAFANA_ADMIN_PASSWORD` from the repository `.env`
and removes its temporary Secret source file after applying it. Grafana's local
login is `admin` plus that value.

Grafana opens the provisioned **Medical center service health** dashboard by
default. It contains RED traffic, 5xx error ratio and p95 latency, plus CPU,
JVM memory, unavailable deployments, restarts and backup age. The separate
**Medical center logs** dashboard queries VictoriaLogs through the
`victoriametrics-logs-datasource` plugin. The plugin and both dashboards are
provisioned from `k8s/base`; Vector reads Kubernetes pod logs and ships them to
VictoriaLogs using its Loki-compatible ingestion API.

The stateless gateway, Doctor Registry API, and Storage API use KEDA CPU scaling. KEDA
2.21.1 needs Kubernetes Metrics Server and is installed before app overlays with
`bash layers/monitoring/k8s/install-keda.sh`. Each target scales between one and
four pods at 70% CPU request utilization; scale-down waits five minutes. Stateful
databases, Valkey, Keycloak dev mode, Vault, and this monitoring stack remain
single replica until their storage or clustering mode supports safe scaling.

Apply the cluster overlay after installing KEDA and the app layers:

```bash
bash layers/monitoring/k8s/install-keda.sh
kubectl apply -k layers/monitoring/k8s/overlays/cluster
```

For a shared cluster, create namespace `monitoring` and Secret `grafana-secrets`
with key `admin-password` using the cluster's secret manager before applying.
The minikube overlay generates that Secret from a temporary env file and removes
the source file after apply.

## Probe endpoints

| Workload | Liveness | Readiness |
| --- | --- | --- |
| Gateway, Doctor Registry API, Storage API | `GET :8081/actuator/health/liveness` | `GET :8081/actuator/health/readiness` |
| Keycloak | `GET :9000/health/live` | `GET :9000/health/ready` |
| Vault dev | `GET :8200/v1/sys/health?standbyok=true&perfstandbyok=true&sealedcode=200&uninitcode=200` | `GET :8200/v1/sys/health?standbyok=true&perfstandbyok=true` |
| VictoriaMetrics | `GET :8428/-/healthy` | `GET :8428/-/ready` |
| VictoriaLogs | `GET :9428/health` | `GET :9428/health` |
| vmalert | `GET :8880/-/healthy` | `GET :8880/-/ready` |
| Grafana | `GET :3000/api/health` | `GET :3000/api/health` |
| Vector | `GET :8686/health` | `GET :8686/health` |
| kube-state-metrics | `GET :8080/livez` | `GET :8081/readyz` |
| PostgreSQL | `pg_isready -U $POSTGRES_USER -d $POSTGRES_DB` | `pg_isready -U $POSTGRES_USER -d $POSTGRES_DB` |
| Valkey | `valkey-cli ping` | `valkey-cli ping` |

PostgreSQL and Valkey use native executable probes rather than HTTP endpoints.
The backup CronJob is a finite job and relies on Kubernetes Job completion and
retry handling; it does not have a continuously running service probe.
