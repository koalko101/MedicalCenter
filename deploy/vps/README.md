# VPS deployment (Ubuntu 24.04 / Debian 12)

This profile runs the project on one VPS with an 8 GiB RAM target, Docker-driver Minikube, Gateway API, Envoy Gateway, cert-manager, four persistent PostgreSQL instances, SeaweedFS, Vault Raft, backups and monitoring. It is a single-node test deployment, not a high-availability production cluster.

## Before starting

1. Prepare a VPS with at least 4 vCPU, 8 GiB RAM, 60 GiB free disk, swap 2–4 GiB, and Ubuntu 24.04 or Debian 12. Install Docker Engine, Minikube, kubectl, Helm, Maven, Java 21, `age`, `socat`, `curl`, `jq`, `openssl`, and `git`. Run Docker as the deployment account.
2. Create `portal.<domain>`, `api.<domain>`, and `auth.<domain>` A records pointing to the VPS public IPv4. Allow inbound TCP 22, 80 and 443 in both the VPS firewall and provider firewall. Start with the ACME staging URL in `.env`; switch `ACME_SERVER` to `https://acme-v02.api.letsencrypt.org/directory` after the HTTP-01 flow works.
3. Generate an age identity on a separate trusted machine, retain the private key offline, and put only its `age1...` recipient in `.env`.
4. Copy `.env.example` to `.env`, set unique random passwords and credentials, configure the registrar's Keycloak subject, Vault tokens (see Vault section), and update `VITE_KEYCLOAK_URL=https://auth.<domain>`. Keep this file private (`chmod 600`).
5. From the repository root run `bash deploy/minikube-vps.sh`. The script starts profile `med-center-vps`, builds and loads images, installs pinned Gateway API dependencies, creates Kubernetes secrets using protected temporary files, renders domain-specific routes, validates/apply manifests and waits for Deployments.

The host retains about 2 GiB RAM for Linux/Docker, and Minikube receives up to 5.5 GiB and 4 CPUs. The script refuses to run below its resource floor, runs `mvn -B clean package`, then builds and loads the containers. Keep the 60 GiB disk monitored; PVC data and image layers share the Minikube disk.

## Public ports for Docker-driver Minikube

Docker-driver node addresses are private bridge addresses. The `EnvoyProxy` uses NodePorts 30080/30443; do not expose those ports publicly. Install the systemd relay after Minikube is created:

```bash
sudo bash deploy/vps/install-systemd.sh
```

Confirm `curl -I http://portal.<domain>` returns an HTTPS redirect. cert-manager can issue the ACME HTTP-01 certificate only after DNS resolves publicly and port 80 reaches the Gateway. Then configure the imported Keycloak web client with `bash deploy/vps/configure-keycloak-client.sh <domain>`, and verify endpoints with `bash deploy/vps/healthcheck.sh <domain>`. Watch `kubectl describe certificate -n med-center med-center-public-tls` if issuance stalls.

## Vault initialization and restricted tokens

The Vault pod starts uninitialized and stays sealed after restart. The first run uses `STORAGE_VAULT_TOKEN=bootstrap-pending` and `BACKUP_VAULT_TOKEN=bootstrap-pending`; storage remains unready and the backup CronJob remains suspended until real restricted tokens are created. Initialize once and store the unseal material and initial root token outside the VPS. Do not copy root credentials into application Secrets. Unseal after initialization and after every restart:

```bash
kubectl exec -n med-center vault-0 -- vault operator init -key-shares=1 -key-threshold=1
kubectl exec -it -n med-center vault-0 -- vault operator unseal
```

Use the initial root token interactively to enable KV v2 at `secret/`, create a storage policy limited to `secret/data/medical/cards/*` and `secret/metadata/medical/cards/*`, and a separate snapshot policy with read access only to `sys/storage/raft/snapshot`. Create separate service tokens, place them in `STORAGE_VAULT_TOKEN` and `BACKUP_VAULT_TOKEN` in `deploy/vps/.env`, then rerun `bash deploy/vps/bootstrap-secrets.sh`. The script resumes the backup CronJob once both tokens are no longer `bootstrap-pending`. Revoke the initial root token after confirming the restricted tokens work. Keep Vault unseal material and root credentials in the operator's offline password vault. Vault uses HTTP only inside the cluster; never publish port 8200.

## Health, backup, restore

Use `kubectl get pods,pvc -A`, `kubectl get gateway,httproute -n med-center`, and the Grafana service inside the cluster. Grafana is not routed publicly. Add a real alert destination before relying on alerts; this repository does not have an operator email or webhook destination configured. After Vault tokens are set and the scheduled job is enabled, run `bash deploy/vps/backup-test.sh` and follow [restore.md](restore.md) on an isolated environment.

Backup runs every 15 minutes with `concurrencyPolicy: Forbid`. PostgreSQL dumps and Vault snapshots are age-encrypted using the offline public recipient. SeaweedFS object copies use a separate backup identity. The receiver/private age identity must remain outside the VPS and cluster. Before accepting real data, perform a restore test into an isolated environment and document recovery time and data loss window. Never delete PVCs or run `minikube delete` as a cleanup step.

## Known completion gates

This profile still requires an actual VPS, domain, DNS and operator secrets. Live ACME issuance, public reachability, certificate renewal, provider firewall behavior, reboot recovery, Vault restore, backup decryption, frontend login, registrar flow, storage access checks, resource load and JavaFX OIDC must be tested on that VPS before calling the deployment operational. For the desktop client, set `MED_CENTER_API_URL=https://api.<domain>`, `MED_CENTER_OIDC_ISSUER=https://auth.<domain>/realms/clinic`, and `MED_CENTER_OIDC_CLIENT_ID=doctor-desktop` before launching it.

The medical-card identifier is currently an administrator-supplied UUID; it is not automatically mapped to a patient's Keycloak `sub`. Define and test that identity mapping before exposing patient-owned medical records. Monitoring evaluates SLI/SLO rules, but no notification destination or VPS host exporter is configured here; add an operator-approved destination and host metrics before relying on alerts or host dashboards.
