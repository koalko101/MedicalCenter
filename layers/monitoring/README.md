# Monitoring layer

This layer owns service health and observability. It deploys VictoriaMetrics
scraping Spring Actuator, Keycloak, Ceph manager metrics, and kube-state-metrics, Vector
collecting Kubernetes pod logs, VictoriaLogs storing them, and Grafana with both
data sources provisioned.

All monitoring Services are `ClusterIP`; there is no Ingress, NodePort, or
LoadBalancer. A cluster operator can open the admin panel locally with
`kubectl port-forward -n monitoring svc/grafana 3000:3000`.
The minikube overlay uses the local Grafana password `grafana_dev_password`;
replace it before using the overlay outside a local development cluster.

Apply the cluster overlay after the app layers:

```zsh
kubectl apply -k layers/monitoring/k8s/overlays/cluster
```

For a shared cluster, create namespace `monitoring` and Secret `grafana-secrets`
with key `admin-password` using the cluster's secret manager before applying.
The minikube overlay generates that Secret for local development.
