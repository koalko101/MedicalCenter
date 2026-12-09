# Medical layer

## Doctor Registry API

`apps/doctor-registry-api` is an internal server application. The only route is
`POST /api/v1/doctors`; the caller needs a Keycloak token with role
`MEDICAL_ADMIN` and audience `doctor-registry-api`. The API creates a Keycloak
account with the `DOCTOR` role, then persists its profile. On a database unique
constraint conflict, it removes the newly-created Keycloak user as compensation.
Temporary passwords are marked temporary in Keycloak and are not stored in the
medical database or returned in the API response.

The API uses Spring WebFlux, parameterized SQL with R2DBC `DatabaseClient`, and
WebClient for non-blocking Keycloak Admin API calls. Concurrent requests share
an in-flight client-credentials token refresh. Flyway uses a separate JDBC
connection only for the schema migration. No doctor profile CRUD
or public Kubernetes route is exposed. To allow doctor enrollment, configure a
confidential Keycloak client named `doctor-registry-api`, grant its service
account only the `realm-management/manage-users` client role, and provision its
generated client secret into the cluster secret manager as
`doctor-registry-secrets/client-secret`. An empty or missing secret keeps the
enrollment integration unusable by default.

On Minikube, set `DOCTOR_REGISTRY_CLIENT_SECRET` in the repository `.env`. The
deploy script configures that value on the Keycloak client and stores the same
value in `doctor-registry-secrets`; no Secret decoding is needed. To enroll a
doctor, assign `MEDICAL_ADMIN` to an administrator in Keycloak's `clinic` realm,
port-forward the internal API, and call it with a bearer token whose audience is
`doctor-registry-api`:

```bash
kubectl port-forward -n med-center svc/doctor-registry-api 8085:8080
curl -X POST http://localhost:8085/api/v1/doctors \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "username":"doctor.ivanova",
    "email":"doctor.ivanova@example.test",
    "firstName":"Anna",
    "lastName":"Ivanova",
    "phone":"+375291234567",
    "specialization":"Cardiology",
    "licenseNumber":"LIC-1001",
    "biography":"Cardiologist with more than ten years of clinical experience.",
    "photoUrl":"https://example.test/doctor.jpg",
    "publicEmail":"doctor@example.test",
    "publicPhone":"+375291234567",
    "officeAddress":"Minsk, Demo Street 1",
    "experienceYears":10,
    "services":[{"name":"Consultation","description":"Initial consultation","price":"80 BYN"}],
    "credentials":[{"title":"Medical degree","institution":"Demo University","issueYear":2012,"documentUrl":"https://example.test/credential.pdf"}],
    "temporaryPassword":"Change-This-Temp-Password-1!"
  }'
```

The response includes `keycloakSubject`, which is used when assigning cards.
The temporary password is not returned by the API; deliver the one supplied in
the request to the doctor securely.

For a disposable demo only, set `DOCTOR_CATALOG_SEED_ENABLED=true` in `.env`.
The API inserts three synthetic, visibly labelled doctor profiles and sample
services after Flyway has prepared the database. The inserts are idempotent and
never overwrite an existing profile. Leave the flag `false` for a real clinic;
seeded records remain in the database if the flag is later disabled, so remove
the demo rows through an approved database maintenance procedure before using
that database for real profiles.

## Trusted Doctor Desktop

`apps/trusted-app` is a local JavaFX application for Windows, Linux and macOS.
It uses OIDC Authorization Code + PKCE, a loopback callback, and keeps its access
token in memory only. It shows assigned cards, an editable DTO JSON view,
version-to-version field diffs, the audit timeline, and file upload/download,
history, restore and delete operations. EHR writes send the current `If-Match`
ETag; a stale version gets HTTP 409 and must be reloaded. Restoring a record or
file appends a version and audit event.

The desktop application never receives a Vault token or a card private key.
Storage retrieves per-card keys from Vault only after checking the doctor's
Keycloak subject against the card assignment. The desktop necessarily displays
decrypted content during a doctor session; protect the workstation with OS disk
encryption, screen lock and restricted local accounts.

Run the app from the repository root with JDK 21 and Maven:

See the [doctor app guide](apps/trusted-app/README.md) for Windows, Linux and
macOS launch and platform-specific packaging instructions.

```bash
export MED_CENTER_API_URL='http://localhost:8084'
export MED_CENTER_OIDC_ISSUER='http://localhost:8080/realms/clinic'
export MED_CENTER_OIDC_CLIENT_ID='doctor-desktop'
mvn -pl layers/medical/apps/trusted-app -am javafx:run
```

The `doctor-desktop` Keycloak client is public, uses PKCE S256, has a fixed
loopback redirect `http://127.0.0.1:18473/callback`, and receives the
`doctor-registry-api` and `storage-api` audiences. For production, set the API
URL and issuer to the TLS Gateway hosts. Build a platform-specific runtime on
each target OS with `mvn -pl layers/medical/apps/trusted-app -am javafx:jlink`.

## Health and scaling

The API exposes `/actuator/health/liveness` and
`/actuator/health/readiness` on management port `8081`. The Deployment uses
those exact paths for startup, liveness and readiness probes. KEDA scales the
stateless API between one and four replicas based on CPU; PostgreSQL and
Keycloak are not horizontally scaled by this `ScaledObject`.

For deployment, Minikube, Gateway API, certificate and production-secret setup,
see the root [deployment guide](../../README.md).
