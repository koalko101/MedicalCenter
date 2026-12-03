# Buffered layer Kubernetes resources

This layer contains the booking gateway, Keycloak, their PostgreSQL databases,
and Valkey. The gateway uses R2DBC for business queries, the database as its
source of truth, and Valkey only as a cache. Keycloak runs with the production
`start` command and persists its realm data in a separate PostgreSQL database.

For the four-command Minikube deployment and the production Gateway API / TLS
overlay, see the root [deployment guide](../../../README.md). Local Minikube
publishes only the gateway and Keycloak NodePorts. Production uses Envoy Gateway
and cert-manager; admin dashboards and Actuator management ports have no public
route.

The cluster overlay requires externally provisioned `gateway-secrets` and
`keycloak-secrets`. Store passwords in the cluster secret manager and do not
copy Minikube credentials into a real cluster. KEDA installation and probes are
described with the other services in the root guide.
