# Backup layer

`backup` runs outside the application namespace and writes to an S3-compatible
object store. Minikube uses SeaweedFS locally; a shared cluster uses the
externally managed S3 endpoint. No Amazon account is required.
Every 15 minutes it creates encrypted logical dumps
of gateway, Keycloak, medical, and storage PostgreSQL, copies the already
encrypted medical file objects, and (when enabled) stores an encrypted Vault
Integrated Storage Raft snapshot. The database dumps and Vault snapshot are
encrypted with an `age` recipient before upload. The private age identity is
created on the operator workstation under
`${XDG_STATE_HOME:-$HOME/.local/state}/med-center/backup-age.key`; it is never
copied into Kubernetes or the backup repository.

Valkey is excluded because it holds a reconstructable cache rather than
authoritative records. The four PostgreSQL databases, S3 medical object bucket,
and persistent Vault key store are the recovery sources of truth.

## Minikube

The full stack flow installs SeaweedFS and uses its local demo credentials for
the medical files and backup buckets. The backup deploy script creates the age
identity outside the repository and its development-only Secret. Start a backup immediately
instead of waiting for the quarter-hour schedule:

```bash
kubectl create job -n backup --from=cronjob/medical-backup medical-backup-now
kubectl logs -n backup -l app=medical-backup --all-containers=true -f
```

Minikube uses Vault's in-memory dev server, so Vault Raft snapshots are disabled
there. The single-node SeaweedFS store exercises the S3 path but is not fault
tolerant; a Minikube/node failure can lose both primary and backup buckets. It
is not disaster recovery storage.

## Production setup and restore

The `cluster` overlay expects Secret `backup-secrets` in namespace `backup`
with keys `age-recipient`, `backup-s3-endpoint`, `s3-access-key`, `s3-secret-key`, source S3 access
keys, all four database usernames/passwords, `vault-address`, and `vault-token`.
Use a persistent Vault Integrated Storage deployment and give the snapshot
token only the required `sys/storage/raft/snapshot` capability. Use a distinct
S3 writer credential scoped to the backup bucket, enable destination-side
versioning and retention/immutability, and set the destination to an independent
storage cluster or failure domain. Create the production bucket before deploying;
the cluster CronJob does not have permission to create buckets.
The Minikube bucket expires objects after 90 days. Choose a production
lifecycle policy that satisfies the organization's records policy and recovery
objectives.
Never store the age private identity in the backup account, cluster Secret,
container image, or repository.

Before production apply, add an egress rule to `backup-job-egress` for only the
resolved S3 and Vault endpoint CIDRs (or route both through an approved egress
gateway). The cluster overlay intentionally keeps egress restricted to the
known in-cluster services; public cloud endpoint ranges vary by provider and
region, so do not replace this with unrestricted internet egress. Configure an
allow-list for the S3 service in the production cluster.

Restore requires an offline copy of the age identity and a clean, isolated
restore environment. Decrypt a database artifact with `age -d -i` and feed the
result to `pg_restore`; restore a Vault snapshot only using the Vault Raft
restore procedure. Restore the Vault key store before starting Storage API.
Run scheduled restore drills and record achieved RPO/RTO before declaring the
backup service production-ready.

The 15-minute schedule sets a **target RPO of 15 minutes**, not a guarantee.
`pg_dump` is a logical backup, not a streaming standby or zero-RPO failover.
Actual recovery point can exceed 15 minutes when a run takes longer or fails.
Minikube's two buckets are in the same single-node object store, not independent
replicas. Production reliability requires an independent storage cluster or
failure domain and verified restore drills. PostgreSQL physical standby/failover is a
separate availability design and is not enabled by these manifests.

The break-glass age identity can decrypt archived database dumps and Vault
snapshots; protect it offline with restricted custody and audit each use.
Application-level card access remains isolated by per-card Vault keys and
doctor assignment. Backup restoration is a privileged recovery operation and
can recover the Vault key store.
