# VPS deployment (Ubuntu 24.04 / Debian 12)

This profile runs the project on one VPS with an 8 GiB RAM target, Docker-driver Minikube, Gateway API, Envoy Gateway, cert-manager, four persistent PostgreSQL instances, SeaweedFS, Vault Raft, backups and monitoring. It is a single-node test deployment, not a high-availability production cluster.

## Before starting

1. Prepare a Linux VPS with Docker Engine, Minikube, Helm, `socat` and `jq`; run Docker as the deployment account. The full stack is designed for 4 vCPU, 8 GiB RAM and about 40 GiB of Minikube disk. An LXC container with fewer resources may start the cluster but can struggle to build images or keep every service ready. Maven and Java run in the project build containers; `age` and `age-keygen` are only needed on a separate trusted machine to create the backup key.
2. Create A records for `<domain>`, `www.<domain>`, `api.<domain>`, `auth.<domain>`, and `monitor.<domain>`, all pointing to the VPS public IPv4. Allow inbound TCP 22, 80 and 443 in both the VPS firewall and provider firewall. Keep the ACME staging URL while checking HTTP-01; set `ACME_SERVER=https://acme-v02.api.letsencrypt.org/directory` for browser-trusted production certificates.
3. Generate an age identity on a separate trusted machine, retain the private key offline, and put only its `age1...` recipient in `.env`.
4. Copy `.env.example` to `.env`, set unique random passwords and credentials, create a separate Keycloak account for each registrar and assign realm role `REGISTRAR`, configure Vault tokens (see Vault section), and set `VITE_KEYCLOAK_URL=https://auth.<domain>`. The example enables visibly labelled fictional doctors and services so the demo has a populated catalog; set `DOCTOR_CATALOG_SEED_ENABLED=false` before using real clinic data. Keep this file private (`chmod 600`).
5. If Helm is missing, install its official Linux binary in the deployment user's home directory (no `sudo` is needed): download a release archive from [the official Helm releases](https://github.com/helm/helm/releases), extract `linux-amd64/helm` to `~/.local/bin/helm`, then add `~/.local/bin` to `PATH`. From the repository root run `bash deploy/minikube-vps.sh`. By default, the script uses the dedicated profile `med-center-vps`; set `MINIKUBE_PROFILE` to use another profile. A new profile starts with containerd and Minikube's single-node bridge CNI, then the script waits for the node to become Ready before building/loading images and installing Gateway API dependencies. Set `MINIKUBE_CPUS`, `MINIKUBE_MEMORY_MIB` or `MINIKUBE_DISK_SIZE` to tune Minikube for the container's actual limits. The default disk size is 40 GiB. If `kubectl` is absent, the script uses `minikube kubectl` for the selected profile. For an LXC where Minikube requires `--force`, set `MINIKUBE_FORCE=true` when running the script; this skips Minikube's environment checks, so use it only after confirming Docker-in-LXC works.

After syncing application, Keycloak theme, or monitoring changes, set `DOCTOR_CATALOG_SEED_ENABLED=true` for a demo catalog and run `bash deploy/vps/refresh-clinic.sh`. It rebuilds and loads the three clinic images, applies the rendered manifests, restarts the matching workloads, and waits for their rollouts. With the demo catalog on, the public booking page shows three clearly labelled fictional doctors and services; the booking API offers 30-minute slots on weekdays from 09:00 to 17:00 Minsk time for the next 30 days. Monitoring ConfigMaps use content hashes, so dashboard and scrape configuration changes trigger fresh pods. To apply only deployment manifests without rebuilding images, use `bash deploy/vps/apply-manifests.sh`.

The host retains about 1.8 GiB RAM for Linux/Docker, and Minikube receives up to 5.5 GiB and 4 CPUs by default. Dockerfiles build the Java services with Maven, then the script loads those images into Minikube. PVC data and image layers share the Minikube disk. For LXC, the host operator controls device passthrough, nested container support, and public port mapping; the guest cannot enable missing host features itself. Confirm that TCP 80/443 can reach the container before expecting public HTTPS or ACME HTTP-01 to work.

## Public ports for Docker-driver Minikube

Docker-driver node addresses are private bridge addresses. The `EnvoyProxy` uses NodePorts 30080/30443; do not expose those ports publicly. Install the systemd relay after Minikube is created:

```bash
sudo bash deploy/vps/install-systemd.sh
```

Confirm `curl -I http://<domain>` returns an HTTPS redirect. cert-manager can issue the ACME HTTP-01 certificate only after all five DNS records resolve publicly and port 80 reaches the Gateway. The deploy script does not install the host relay; run `sudo bash deploy/vps/install-systemd.sh` from the non-root deployment account after Minikube is created. Then run `bash deploy/vps/configure-keycloak-client.sh`; it reads `DOMAIN` from `deploy/vps/.env`, configures the public redirects, enables self-registration, and ensures new registrations receive the `USER` role. It prompts for the Keycloak admin password. Run it after Keycloak is ready and whenever the existing realm needs these settings applied. Verify endpoints with `bash deploy/vps/healthcheck.sh <domain>`. Watch the certificate and challenges with `minikube -p med-center-vps kubectl -- describe certificate,challenge -n med-center` if issuance stalls. A certificate issued by the staging server is intentionally untrusted by browsers.

The certificate's Common Name may be the root host; browsers validate the Subject Alternative Name list for each hostname. The Gateway shares one certificate Secret across the root, `www`, `api`, `auth`, and `monitor` listeners, and cert-manager derives the names from those listeners. Check the certificate actually served for a host with `echo | openssl s_client -connect auth.<domain>:443 -servername auth.<domain> 2>/dev/null | openssl x509 -noout -subject -issuer -ext subjectAltName`, replacing the host with each route as needed. Ensure `.env` uses the production ACME directory for trusted certificates. Public HTTP is redirected to HTTPS; TLS terminates at the Gateway and backend connections remain HTTP inside the Kubernetes network.

The public routes are `https://<domain>` and `https://www.<domain>` (patient portal with Keycloak sign-in and self-registration), `https://api.<domain>` (API), `https://auth.<domain>` (Keycloak), and `https://monitor.<domain>` (Grafana). Self-registered accounts receive the `USER` role; administrator-created registrar accounts remain separate. Sign in to Grafana with username `admin` and `GRAFANA_ADMIN_PASSWORD` from `.env`. The dashboards are **Service health** (RED and golden signals) and **Medical center logs** (VictoriaLogs); the dashboards and raw VictoriaMetrics/VictoriaLogs APIs are not intended for public anonymous access. The monitor hostname needs an A record and a valid certificate. TLS terminates at the public Gateway; HTTP between Gateway and in-cluster services is internal cluster traffic.

For local-only access to Grafana before public DNS and HTTPS are ready, run this on the VPS and keep it open:

```bash
minikube -p med-center-vps kubectl -- port-forward -n monitoring svc/grafana 3000:3000
```

Then create an SSH tunnel from your computer with `ssh -N -L 3000:127.0.0.1:3000 <user>@<vps-ip>` and open `http://localhost:3000`.

## Vault initialization and restricted tokens

The Vault pod starts uninitialized and stays sealed after restart. The first run uses `STORAGE_VAULT_TOKEN=bootstrap-pending` and `BACKUP_VAULT_TOKEN=bootstrap-pending`; storage remains unready and the backup CronJob remains suspended until real restricted tokens are created. Initialize once and store the unseal material and initial root token outside the VPS. Do not copy root credentials into application Secrets. Unseal after initialization and after every restart:

```bash
minikube -p med-center-vps kubectl -- exec -n med-center vault-0 -- vault operator init -key-shares=1 -key-threshold=1
minikube -p med-center-vps kubectl -- exec -it -n med-center vault-0 -- vault operator unseal
```

Use the initial root token interactively to enable KV v2 at `secret/`, create a storage policy limited to `secret/data/medical/cards/*` and `secret/metadata/medical/cards/*`, and a separate snapshot policy with read access only to `sys/storage/raft/snapshot`. Create separate service tokens, place them in `STORAGE_VAULT_TOKEN` and `BACKUP_VAULT_TOKEN` in `deploy/vps/.env`, then rerun `bash deploy/vps/bootstrap-secrets.sh`. The script updates Kubernetes Secrets, restarts the Storage API so it reads its new token, and resumes the backup CronJob once both tokens are no longer `bootstrap-pending`. Check it with `minikube -p med-center-vps kubectl -- rollout status deployment/sensitive-data-repository -n med-center --timeout=120s`. Revoke the initial root token after confirming the restricted tokens work. Keep Vault unseal material and root credentials in the operator's offline password vault. Vault uses HTTP only inside the cluster; never publish port 8200.

## Health, backup, restore

Use `kubectl get pods,pvc -A`, `kubectl get gateway,httproute -n med-center`, and the Grafana service inside the cluster. Grafana is not routed publicly. Add a real alert destination before relying on alerts; this repository does not have an operator email or webhook destination configured. After Vault tokens are set and the scheduled job is enabled, run `bash deploy/vps/backup-test.sh` and follow [restore.md](restore.md) on an isolated environment.

Backup runs every 15 minutes with `concurrencyPolicy: Forbid`. PostgreSQL dumps and Vault snapshots are age-encrypted using the offline public recipient. SeaweedFS object copies use a separate backup identity. The receiver/private age identity must remain outside the VPS and cluster. Before accepting real data, perform a restore test into an isolated environment and document recovery time and data loss window. Never delete PVCs or run `minikube delete` as a cleanup step.

## Known completion gates

This profile still requires an actual VPS, domain, DNS and operator secrets. Live ACME issuance, public reachability, certificate renewal, provider firewall behavior, reboot recovery, Vault restore, backup decryption, frontend login, registrar flow, storage access checks, resource load and JavaFX OIDC must be tested on that VPS before calling the deployment operational. Build the desktop client with `-Dmed.center.domain=<domain>`; it derives the API and Keycloak URLs from that domain.

The medical-card identifier is currently an administrator-supplied UUID; it is not automatically mapped to a patient's Keycloak `sub`. Define and test that identity mapping before exposing patient-owned medical records. Monitoring evaluates SLI/SLO rules, but no notification destination or VPS host exporter is configured here; add an operator-approved destination and host metrics before relying on alerts or host dashboards.
