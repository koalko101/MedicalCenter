# Restore drill

Run this only in an isolated recovery cluster or disposable environment. Do not restore test backups over the live PVCs. The private age identity must be available offline on the recovery workstation; it is never copied into Kubernetes.

## Verify and decrypt a PostgreSQL dump

Download one encrypted object from `medical-backups/postgres/<database>/<timestamp>.dump.age` using the backup S3 account. Inspect its type and size, then decrypt to a protected temporary file:

```bash
umask 077
age --decrypt --identity /secure/offline/backup-age.key \
  --output /secure/restore/gateway.dump \
  /secure/downloads/gateway.dump.age
pg_restore --list /secure/restore/gateway.dump
```

Create an empty database with the original database name and compatible PostgreSQL major version. Restore with an operator-provided password using a protected `PGPASSFILE` (mode `0600`):

```bash
pg_restore --clean --if-exists --no-owner --exit-on-error \
  --host=<isolated-postgres-host> --username=<database-user> \
  --dbname=<database-name> /secure/restore/gateway.dump
```

Repeat for `keycloak`, `medical` and `storage`; check Flyway history and application-level reads. Rotate temporary test credentials and securely erase decrypted files after the drill.

## Restore Vault Raft snapshot

Download `medical-backups/vault/<timestamp>.raft.age`, decrypt it on a protected recovery workstation, initialize a separate Vault cluster, and restore the snapshot using the matching Vault version and the Vault operator procedure. Unseal it with the recovery cluster's unseal keys and verify the expected KV v2 paths. Never replace the live Vault PVC as part of this test.

## Verify object copies and record outcome

Compare object counts and representative checksums for `medical-files` and `medical-backups/objects/medical-files`. Restore a test file through the storage API and verify the ciphertext can be read with the recovered Vault key. Record backup timestamp, recovery start/end, missing data, and any manual steps. The backup schedule targets a 15 minute interval; the demonstrated RPO/RTO must be measured by this drill.
