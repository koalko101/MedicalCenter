# Gateway on minikube

`gateway.yaml` deploys the gateway and its ClusterIP service. It expects services
named `gateway-postgres`, `gateway-valkey`, and `keycloak` in the same namespace.
Keycloak must issue tokens with `http://keycloak:8080/realms/clinic` as the issuer.

Build the image into minikube and create the database credentials before applying:

```powershell
minikube image build -t buffered-gateway:latest .
kubectl create secret generic gateway-secrets `
  --from-literal=postgres-username=gateway `
  --from-literal=postgres-password=<database-password>
kubectl apply -f layers/buffered/k8s/gateway.yaml
```

The management port is 8081. Kubernetes probes use Spring Actuator
`/actuator/health/liveness` and `/actuator/health/readiness` on that port. The
manifest expects the PostgreSQL, Valkey, and Keycloak services to be deployed
separately; the local `docker-compose.yaml` provides a complete development
stack with separate PostgreSQL instances for the gateway and Keycloak.

## Ticket API

- `POST /api/v1/tickets` — a `USER` books for their own Keycloak subject.
- `GET /api/v1/tickets/mine` — a `USER` lists their tickets.
- `DELETE /api/v1/tickets/{id}` — a `USER` cancels their own ticket.
- `POST /api/v1/tickets/registrar` — a `REGISTRAR` books for a supplied `patientSubject`.

Self-registration in Keycloak grants only `USER`. An administrator assigns
`REGISTRAR` in the Keycloak Admin Console and sets `REGISTRAR_SUBJECT` to that
account's Keycloak subject in the gateway secret/environment. The gateway grants
the registrar authority only to that subject, so a second account cannot use the
registrar API even if it is accidentally assigned the realm role. With no subject
configured, registrar access is disabled.
