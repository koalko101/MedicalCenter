# Kubernetes deployments

Kustomize is split into a shared `base` and two overlays:

- `overlays/minikube` creates local development Secrets and exposes the gateway
  on NodePort `30080` and Keycloak on NodePort `30081`.
- `overlays/cluster` keeps services internal and expects `gateway-secrets` and
  `keycloak-secrets` to be created by the target cluster's secret manager.

## Start the whole stack in minikube

Run these four commands from the repository root in Linux/zsh:

```zsh
minikube start
docker compose -f docker-compose.build.yaml build
minikube image load buffered-gateway:latest && minikube image load med-center-keycloak:26.8.1-clinic
zsh layers/buffered/k8s/overlays/minikube/deploy.zsh
```

The minikube overlay starts gateway PostgreSQL, Keycloak PostgreSQL, Valkey,
Keycloak, and gateway. Its development credentials are defined in the overlay;
replace them before using this setup outside a local development cluster.

The deploy script sets the Keycloak issuer to the current minikube IP. Gateway
is available at `http://$(minikube ip):30080`; Keycloak is at
`http://$(minikube ip):30081`. The imported realm is `clinic`, and the custom
login theme is included in the Keycloak image. Pods and startup status can be watched
with:

```zsh
kubectl -n med-center get pods --watch
```

The deployment uses Actuator liveness/readiness probes for gateway and Keycloak
health probes on Keycloak's management port. Gateway console logs use Spring
Boot ECS JSON. Set `APP_SECURITY_CSRF_ENABLED=true` on the gateway Deployment to
enable CSRF; the local bearer-token API defaults to `false`.

Self-registration in Keycloak grants only `USER`. To enable the one registrar,
assign the `REGISTRAR` realm role to its Keycloak account and change
`gateway-secrets` key `registrar-subject` to that account's subject. The gateway
only grants registrar authority to the configured subject.

## Apply to an existing cluster

Build and publish the app images to a registry reachable by the cluster, then
set the image names/tags in `base/gateway.yaml` and `base/keycloak.yaml` (or add
image transformations in the overlay). Create namespace `med-center` and the
`gateway-secrets` Secret with `postgres-username` and `postgres-password` keys,
plus the `keycloak-secrets` Secret with those database keys and
`admin-username`/`admin-password`. Then apply:

```zsh
kubectl apply -k layers/buffered/k8s/overlays/cluster
```

Both overlays currently deploy the PostgreSQL and Valkey workloads from the
base, each with a PVC for PostgreSQL data. The cluster overlay does not include
development Secret values or NodePort exposure.
