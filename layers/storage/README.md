# Storage layer

Runtime database access is explicit SQL over R2DBC `DatabaseClient`. JDBC is
used only by Flyway to apply schema migrations.

`sensitive-data-repository` stores the declared `PatientEhrDto` as immutable,
encrypted PostgreSQL versions and stores encrypted arbitrary file bytes in S3.
Each card has its own ML-KEM-768 key pair. The public key is in PostgreSQL; its
private key is kept in Vault KV v2 at `secret/data/medical/cards/<patient-id>`.
Every stored EHR or file version gets a fresh ML-KEM encapsulation and a fresh
AES-256-GCM key, nonce, and authenticated context. There is no shared card
decryption key. File names and MIME types are inside the encrypted S3 object.

The API accepts Keycloak access tokens with audience `storage-api`. Only
`MEDICAL_ADMIN` can assign a card to one doctor. Only that doctor's Keycloak
`sub` can read or change the card and its files; administrators do not get a
read bypass. Assignment is immutable through this API. A future transfer must
be an explicit audited operation with a key rewrapping plan.

When importing the updated Keycloak realm into an existing Keycloak database,
the realm import does not overwrite that existing realm. Add the `storage-api`
audience mapper to the `clinic-frontend` client's access tokens through the
Keycloak Admin Console, or recreate the disposable local realm.

## Record, file, and history API

- `POST /api/v1/admin/cards` assigns a `patientId` to one `doctorSubject` and
  creates the per-card ML-KEM key pair.
- `GET /api/v1/cards` lists only cards assigned to the authenticated doctor's
  Keycloak `sub`.
- `GET` and `PUT /api/v1/cards/{patientId}/ehr` read or replace the full
  `PatientEhrDto`. `GET` returns the current version as an ETag; `PUT` requires
  the matching quoted ETag in `If-Match`. A stale write returns HTTP 409. The
  returned change summary identifies changed top-level DTO fields; values stay
  encrypted in PostgreSQL.
- `GET /api/v1/cards/{patientId}/ehr/versions` lists immutable snapshots.
- `POST /api/v1/cards/{patientId}/ehr/restore/{version}` restores an earlier
  snapshot as a new version.
- `POST /api/v1/cards/{patientId}/files` uploads any file as multipart field
  `file`; list, download, delete, versions, and restore use
  `/api/v1/cards/{patientId}/files` and `/.../{fileId}` routes.
- `GET /api/v1/cards/{patientId}/audit` lists actor subject, action, resource,
  version, timestamp, and change summary. Database triggers reject updates and
  deletes of version and audit rows. File deletion creates a tombstone; it
  retains old encrypted objects so they can be restored.

An administrator with `MEDICAL_ADMIN` assigns a patient UUID to the subject
returned by Doctor Registry API:

```bash
kubectl port-forward -n med-center svc/sensitive-data-repository 8084:8080
curl -X POST http://localhost:8084/api/v1/admin/cards \
  -H "Authorization: Bearer $ADMIN_ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"patientId":"00000000-0000-4000-8000-000000000001","doctorSubject":"<keycloakSubject>"}'
```

The doctor then signs in to the JavaFX app and edits the assigned EHR or files.
The app reads the current ETag and sends `If-Match` for writes; a stale version
must be reloaded before saving.

Writes are append-only. Restoring never rewrites an old snapshot. PostgreSQL
keeps ciphertext, nonce, KEM encapsulation, identifiers, version metadata, and
audit fields. S3 object keys are random IDs. File upload and download stream
through temporary files rather than buffering large objects in the Java heap.
The multipart limit is configurable with `STORAGE_MAX_FILE_SIZE` and defaults
to 5 GB, matching a single S3 PUT operation. Decrypted data is staged briefly
in the Storage container while serving a download, then deleted.

## Local Compose

Build and start with the root-level Docker Compose instructions. The Storage
API binds to `127.0.0.1:8084`; Vault binds to local port `8200`.
Compose connects to an S3-compatible endpoint at `S3_ENDPOINT` using `S3_ACCESS_KEY` and
`S3_SECRET_KEY` from `.env`. Copy `.env.example` to `.env` and set credentials
for a pre-created `medical-files` bucket. The endpoint must be reachable
from Docker; Compose does not expose object storage. API routes remain bearer-token protected. For local
development the compose file uses a Vault dev server and its root token.
**Vault dev storage is in memory. Restarting or
recreating that Vault loses every card private key and makes existing encrypted
records unreadable. Use a persistent, initialized Vault for any data that must
survive restarts.**

## Kubernetes

`k8s/overlays/minikube` installs SeaweedFS as a local S3-compatible store and a
Vault dev server. It is disposable and non-redundant: recreating Vault loses
the keys, and losing the Minikube node loses stored files. This local S3 service
avoids external block-device requirements. `k8s/overlays/cluster` deploys the Storage
API and its PostgreSQL database and expects externally managed Vault, S3, and
Kubernetes Secrets. Replace the example issuer, Vault, and S3 endpoints in
`external-services-patch.yaml` and create `storage-secrets` in namespace
`med-center` with `postgres-username`, `postgres-password`, `vault-token`,
`s3-access-key`, and `s3-secret-key`. The S3 bucket must already exist for the
cluster overlay, and the S3 identity should be scoped to that bucket. The
Minikube overlay creates its demo bucket asynchronously through the Spring
reactive health check when S3 reports that it is missing.

Use a Vault KV v2 mount and a dedicated token with only create/read access to
card keys. For a `secret/` mount, a minimal policy is:

```hcl
path "secret/data/medical/cards/*" {
  capabilities = ["create", "read"]
}
```

The production Vault token is held by the Storage service, so protect it with
Kubernetes secret management and restrict network access to Vault. The
application checks doctor ownership before requesting a private key. The
Minikube root token is only for local disposable data.

## Run

```bash
kubectl apply -k layers/storage/k8s/overlays/cluster
```

On Minikube, use `bash layers/storage/k8s/overlays/minikube/deploy.sh`. The
service is `ClusterIP`; the monitoring layer scrapes its Actuator metrics.
