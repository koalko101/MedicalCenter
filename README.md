# Med Center

Демонстрационная многослойная система для записи в клинику и ведения электронной
медицинской карты. Серверные API используют WebFlux и R2DBC; данные карт и файлов
шифруются отдельно для каждой карты, закрытые ключи хранятся в Vault, а
зашифрованные файлы — в self-hosted Ceph RGW.

## Состав

- `layers/buffered` — Gateway, Keycloak, PostgreSQL и Valkey.
- `layers/medical` — регистрация врачей администратором и локальное приложение
  врача на JavaFX (`trusted-app`).
- `layers/storage` — API карты, версии, аудит и файлы; PostgreSQL, Vault и Ceph.
- `layers/backup` — резервные копии PostgreSQL, Vault и Ceph.
- `layers/monitoring` — VictoriaMetrics, VictoriaLogs, Grafana и SLI/SLO.
- `deploy/k8s/overlays/production` — публичный Gateway API и TLS-маршруты.

Подробности отдельных слоёв: [Medical](layers/medical/README.md),
[Storage](layers/storage/README.md), [Backup](layers/backup/README.md) и
[Monitoring](layers/monitoring/README.md).

## Быстрый запуск Minikube

Нужны Docker, Minikube, `kubectl`, Helm, `age`, Linux и zsh. Рекомендуется не
менее 6 CPU, 10 GiB RAM и 60 GiB диска. Ceph и Vault в Minikube — одноузловые
демонстрационные экземпляры; используйте только синтетические данные.

Из корня проекта:

```zsh
minikube start --kubernetes-version=v1.36.0 --cpus=6 --memory=10240 --disk-size=60g && minikube addons enable metrics-server
docker compose --profile backup-build build && for image in buffered-gateway:1.0.0 med-center-keycloak:26.8.1-clinic med-center-doctor-registry-api:1.0.0 med-center-sensitive-data-repository:1.0.0 med-center-backup-agent:1.0.0; do minikube image load "$image"; done
zsh layers/monitoring/k8s/install-keda.zsh && zsh layers/buffered/k8s/overlays/minikube/deploy.zsh && zsh layers/medical/k8s/overlays/minikube/deploy.zsh && zsh layers/storage/k8s/overlays/minikube/deploy.zsh && kubectl apply -k layers/monitoring/k8s/overlays/minikube && zsh layers/backup/k8s/overlays/minikube/deploy.zsh
```

Portal: `http://$(minikube ip):30080`; Keycloak:
`http://$(minikube ip):30081`. Для запуска локального приложения врача откройте
отдельные терминалы:

```zsh
kubectl port-forward -n med-center svc/sensitive-data-repository 8084:8080
```

```zsh
export MED_CENTER_API_URL=http://localhost:8084
export MED_CENTER_OIDC_ISSUER="http://$(minikube ip):30081/realms/clinic"
export MED_CENTER_OIDC_CLIENT_ID=doctor-desktop
mvn -pl layers/medical/apps/trusted-app -am javafx:run
```

Для production замените домены в `deploy/k8s/overlays/production`, настройте
Gateway API, Envoy Gateway, cert-manager и публичные DNS A/AAAA записи. Перед
выдачей сертификатов Let's Encrypt проверьте маршрут с ACME staging issuer.

## Передача секретов и ключей

`.env.example` — шаблон только для локального Docker Compose. Скопируйте его,
задайте случайные пароли и ограничьте доступ к файлу:

```zsh
cp .env.example .env
chmod 600 .env
```

Не используйте демонстрационные значения Compose в общем или production-кластере.
Файл `.env` не храните вместе с исходниками, резервными копиями проекта или в
общей папке; передавайте секреты через утверждённый менеджер секретов.

Для production предпочтителен внешний secret manager (например, Vault) с
External Secrets Operator или Secrets Store CSI Driver. В репозитории настроены
потребители Kubernetes Secrets, но синхронизацию из внешнего secret manager
нужно настроить для своего кластера. Приложения ожидают такие имена и ключи:

| Namespace | Secret | Ключи |
|---|---|---|
| `med-center` | `gateway-secrets` | `postgres-username`, `postgres-password`, `registrar-subject` |
| `med-center` | `keycloak-secrets` | `postgres-username`, `postgres-password`, `admin-username`, `admin-password` |
| `med-center` | `medical-secrets` | `postgres-username`, `postgres-password` |
| `med-center` | `doctor-registry-secrets` | `client-secret` |
| `med-center` | `storage-secrets` | `postgres-username`, `postgres-password`, `vault-token`, `s3-access-key`, `s3-secret-key` |
| `backup` | `backup-secrets` | `age-recipient`, S3 credentials/endpoints, Vault token/address и учётные данные четырёх БД; см. [Backup](layers/backup/README.md) |
| `monitoring` | `grafana-secrets` | `admin-password` |

Создайте эти Secrets **до** `kubectl apply -k deploy/k8s/overlays/production`.
Если внешний secret manager пока не подключён, временно храните отдельный файл
для каждого namespace вне проекта с правами `0600`. Передавайте его так:

```zsh
kubectl create secret generic gateway-secrets -n med-center \
  --from-env-file=/secure/path/gateway.env
```

В файле укажите требуемые пары `key=value` из таблицы. Не передавайте значения
через `--from-literal`, аргументы shell или открытые YAML-файлы. Удалите временные
файлы после загрузки в менеджер секретов; Kubernetes Secrets не сохраняйте в
исходном дереве.

Kubernetes Secret сам по себе — base64-кодирование, а не шифрование. В кластере
включите encryption at rest через KMS, выдавайте минимальный RBAC-доступ к
Secrets, ограничьте сеть до Vault и хранилища и включите TLS между компонентами.
Используйте разные случайные пароли и отдельные Ceph RGW credentials для
медицинских объектов и резервных копий.

Закрытые ключи карточек создаются отдельно и хранятся в Vault KV v2; root token
Vault нельзя передавать приложению или использовать в production. Для приложения
выдайте отдельный ограниченный token с доступом только к нужным операциям и
путям ключей. Backup использует age: публичный recipient передаётся в кластер,
а приватный identity хранится отдельно от кластера, предпочтительно offline,
например на зашифрованном съёмном носителе. Не помещайте его в образ, Secret
кластера или резервируемую вместе с данными папку. Проведите пробное восстановление
с независимой копией identity до загрузки реальных данных.

Для production используйте отдельные отказоустойчивые PostgreSQL, Ceph RGW и
Vault с постоянным хранилищем. Проверьте probes, сетевые политики, ротацию
секретов и восстановление backup перед подключением пользователей.
