# Gateway and Keycloak on minikube

`gateway.yaml` deploys the gateway; `keycloak.yaml` deploys Keycloak. They expect
PostgreSQL services named `gateway-postgres` and `keycloak-postgres`, plus
`gateway-valkey`, in the same namespace. The manifests include the application
Deployments and Services; the database and Valkey workloads are separate.

Build both app images with Compose and load them into minikube:

```powershell
docker compose -f docker-compose.build.yaml build
minikube image load buffered-gateway:latest
minikube image load med-center-keycloak:26.8.1-clinic
```

Create credentials and apply the manifests:

```powershell
kubectl create secret generic gateway-secrets `
  --from-literal=postgres-username=gateway `
  --from-literal=postgres-password=<gateway-database-password> `
  --from-literal=registrar-subject=<keycloak-subject>
kubectl create secret generic keycloak-secrets `
  --from-literal=postgres-username=keycloak `
  --from-literal=postgres-password=<keycloak-database-password> `
  --from-literal=admin-username=admin `
  --from-literal=admin-password=<keycloak-admin-password>
kubectl apply -f layers/buffered/k8s/
```

Keycloak issues tokens with issuer `http://keycloak:8080/realms/clinic`. Its
custom image contains the realm import and Vaadin-like login theme. Gateway
probes use Actuator `/actuator/health/liveness` and
`/actuator/health/readiness` on management port 8081. Keycloak probes use its
management interface on port 9000.

Gateway console logs use Spring Boot's built-in ECS JSON format. Set
`APP_SECURITY_CSRF_ENABLED=true` in the gateway environment to enable CSRF
protection; the default is `false` for bearer-token API clients.

## Ticket API

- `POST /api/v1/tickets` — a `USER` books for their own Keycloak subject.
- `GET /api/v1/tickets/mine` — a `USER` lists their tickets.
- `DELETE /api/v1/tickets/{id}` — a `USER` cancels their own ticket.
- `POST /api/v1/tickets/registrar` — a `REGISTRAR` books for a supplied `patientSubject`.

Keycloak self-registration grants only `USER`. An administrator assigns
`REGISTRAR` and sets `REGISTRAR_SUBJECT` to that account's Keycloak subject in
the gateway configuration. The gateway grants registrar authority only to that
subject; with no subject configured, registrar access is disabled.
