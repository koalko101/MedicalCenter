# Med Center

Платформа для цифрового рабочего процесса клиники: аутентификация пациентов и
персонала, запись на приём, защищённые медицинские карты, история изменений и
работа с диагностическими файлами. Архитектура разделяет контур приложений,
медицинские данные, резервирование и наблюдаемость, чтобы компоненты можно было
развивать и эксплуатировать независимо.

## Архитектура

| Слой | Назначение |
|---|---|
| **Buffered** | Reactive Gateway, Keycloak, PostgreSQL и Valkey для регистрации пользователей и записи на приём. |
| **Medical** | API административного управления врачами и локальное приложение врача для просмотра и изменения назначенных карт. |
| **Storage** | Reactive API медицинских карт, версий, аудита и файлов; PostgreSQL, Vault и self-hosted S3-compatible storage. |
| **Backup** | Изолированные задания резервирования БД, зашифрованных объектов и ключевого хранилища. |
| **Monitoring** | VictoriaMetrics, VictoriaLogs, Grafana, SLI/SLO, оповещения и golden signals. |

Серверные API построены на Spring WebFlux и R2DBC. Все SQL-запросы заданы явно.
Файловый ввод-вывод в S3 и обращения к Keycloak/Vault выполняются через
асинхронные клиенты. Desktop-приложение врача — отдельное локальное JavaFX
приложение для Windows, Linux и macOS.

## Данные и контроль доступа

- Доступ к карте ограничен назначенным врачом; администратор управляет
  назначением, но не получает обходного доступа к медицинскому содержимому.
- Записи карты и файлов версионируются. История и аудит append-only; восстановление
  создаёт новую версию. `If-Match` и блокировка строки карты защищают изменения
  от гонок и возвращают HTTP 409 при устаревшей версии.
- Для каждой карты создаётся отдельный ML-KEM-768 ключевой материал; содержимое
  защищается AES-256-GCM. Закрытые ключи хранятся в Vault KV v2, произвольные
  файлы — в self-hosted S3-compatible storage.
- Backup шифруется с помощью `age`. Приватный identity ключ хранится вне кластера;
  его потеря означает невозможность расшифровать архивы.
- Readiness и liveness endpoints, метрики, логи и алерты подготовлены для
  Kubernetes. Monitoring доступен только из доверенного административного контура.

Криптографическая схема и инфраструктурные manifests требуют независимого
security review перед обработкой реальных медицинских данных.

## Локальная среда оценки

Нужны Linux или WSL2, Docker Engine с Compose, Minikube, `kubectl`, Bash,
OpenSSL, `curl`, `jq` и `age`.
Рекомендуемая конфигурация Minikube: up to 4 CPU, 5.5 GiB RAM (reserve 2 GiB for the host) и 60 GiB диска. Скрипт
собирает образы, устанавливает KEDA и локальное S3-хранилище SeaweedFS, затем
разворачивает все слои:

```bash
cp .env.example .env
# При необходимости измените локальные значения в .env.
bash deploy/minikube.sh
```

Скрипты читают пароли и локальные S3 credentials из `.env`; вручную декодировать
Kubernetes Secrets не нужно. Значения из `.env` применяются при первом развёртывании,
а затем переиспользуются при повторных запусках. Чтобы изменить пароль БД на уже
созданном persistent volume, нужно синхронно сменить пароль и в самой БД.
Файл `.env` игнорируется Git, сохраните его для повторного запуска.

По завершении скрипт выводит адреса портала и Keycloak. Приватный ключ backup
создаётся на рабочей станции в `${XDG_STATE_HOME:-$HOME/.local/state}/med-center/`;
скопируйте его на отдельный зашифрованный носитель и ограничьте доступ.

Секреты Minikube создаются генераторами Kustomize из временных файлов с правами
`0600`. Скрипты удаляют эти файлы после применения manifests. Kubernetes Secret
объекты остаются в кластере: они нужны для перезапуска подов и не могут безопасно
удаляться после старта приложения. Повторное развёртывание использует уже созданные
значения, чтобы не рассинхронизировать пароли и persistent volumes.

Для запуска приложения врача перенаправьте локальные порты к API хранилища и Keycloak. Откройте два терминала и оставьте обе команды запущенными:

```bash
minikube -p med-center-vps kubectl -- port-forward -n med-center svc/sensitive-data-repository 8084:8080
```

```bash
minikube -p med-center-vps kubectl -- port-forward -n med-center svc/keycloak 8080:8080
```

Во втором окне приложения:

```bash
mvn -f layers/medical/apps/trusted-app/pom.xml javafx:run
```

Для выпуска приложения врача под Windows, macOS и Linux с доменом клиники откройте GitHub Actions → **Doctor Desktop Packages** и запустите workflow, указав домен один раз.

## Учётные записи и рабочий процесс

- **Пациент:** зарегистрируйтесь через страницу входа Keycloak. В портале откройте
  `/appointments`, выберите опубликованного врача, дату и свободное время. Там же
  отображаются личные записи и доступна отмена будущего приёма. При запуске через
  Docker Compose портал доступен по адресу `http://localhost:8082/appointments`.
- **Регистратор:** в Admin Console Keycloak откройте realm `clinic`, создайте отдельную учётную запись для каждого сотрудника и назначьте ей realm role `REGISTRAR`. Gateway разрешает операции регистратора всем пользователям с этой ролью; `REGISTRAR_SUBJECT` больше не используется.
  Чтобы разрешить только одну активную сессию регистратора, настройте в Keycloak Browser flow условный subflow для realm role `REGISTRAR`. Добавьте обязательный `User Session Count Limiter` после проверки учётных данных, установите лимит сессий realm `1`, лимит клиента `0` и поведение `Deny new session`. Оставьте ограничитель внутри subflow для роли, чтобы не ограничивать пациентов. Keycloak рекомендует не размещать ограничитель на верхнем уровне Browser flow из-за повторной аутентификации через SSO cookie.
  Второй вход с теми же учётными данными будет отклонён, пока активная сессия не завершится. У каждого регистратора должна быть своя учётная запись; не используйте общий пароль.
- **Врач:** отдельной формы создания профиля нет. Администратор Keycloak назначает
  своей учётной записи realm role `MEDICAL_ADMIN`, затем вызывает защищённый
  `POST /api/v1/doctors` с токеном audience `doctor-registry-api`. API создаёт врача
  с ролью `DOCTOR` и временным паролем. Временный пароль передайте врачу отдельно.
- **Изменение карты:** администратор назначает карту врачу через
  `POST /api/v1/admin/cards` (нужен `MEDICAL_ADMIN`). Врач входит в JavaFX-приложение,
  открывает назначенную карту и сохраняет изменения как новую версию. История и аудит
  доступны для назначенной карты; редактирование защищено `If-Match`.
- **Наблюдение:** выполните `kubectl port-forward -n monitoring svc/grafana 3000:3000`,
  откройте `http://localhost:3000` и войдите как `admin` с паролем
  `GRAFANA_ADMIN_PASSWORD` из `.env`. Дашборд показывает состояние и метрики сервисов;
  логи доступны в Grafana Explore.

Doctor Registry API пока управляется через защищённый API, не через веб-форму.
Форматы запросов описаны в [Medical](layers/medical/README.md), назначение карт — в
[Storage](layers/storage/README.md).

Minikube разворачивает SeaweedFS и Vault в dev-режиме: это среда оценки,
а не отказоустойчивая инсталляция. Не используйте в ней реальные персональные
или медицинские данные.

## Передача и хранение секретов

### Локальный Docker Compose

`.env.example` содержит локальные demo credentials, чтобы после копирования не
приходилось извлекать значения из Kubernetes Secrets. Замените их перед общим
показом; не используйте их в общем кластере:

```bash
cp .env.example .env
chmod 600 .env
```

Команды `docker compose --profile backup-build build` и `docker compose up -d`
собирают образы и запускают локальный стек. Для запуска заранее подготовьте S3-compatible object store,
бакет `medical-files` и credentials в `.env`. Compose Vault работает в dev-режиме
и теряет ключи после перезапуска; его root token и учётные данные из локального
шаблона не предназначены для production.

### Kubernetes и production

Production overlay читает Kubernetes Secrets и не содержит Secret-генераторов с
учётными данными. Перед установкой подключите корпоративный secret manager,
например Vault, через External Secrets Operator или Secrets Store CSI Driver.
Синхронизацию этих объектов с внешним хранилищем необходимо настроить для целевого
кластера. Требуемые Secret names и ключи:

| Namespace | Secret | Ключи |
|---|---|---|
| `med-center` | `gateway-secrets` | `postgres-username`, `postgres-password` |
| `med-center` | `keycloak-secrets` | `postgres-username`, `postgres-password`, `admin-username`, `admin-password` |
| `med-center` | `medical-secrets` | `postgres-username`, `postgres-password` |
| `med-center` | `doctor-registry-secrets` | `client-secret` |
| `med-center` | `storage-secrets` | `postgres-username`, `postgres-password`, `vault-token`, `s3-access-key`, `s3-secret-key` |
| `backup` | `backup-secrets` | age recipient, S3 credentials и endpoints, Vault и учётные данные четырёх БД; см. [Backup](layers/backup/README.md) |
| `monitoring` | `grafana-secrets` | `admin-password` |

При временном ручном bootstrap передавайте значения из защищённого файла с
правами `0600`, расположенного вне репозитория и workspace:

```bash
kubectl create secret generic gateway-secrets -n med-center \
  --from-env-file=/secure/path/gateway.env
```

Файл содержит пары `key=value` с ключами из таблицы. Не помещайте значения в
аргументы команд, shell history, manifests или CI logs. После передачи удалите
временный файл. Для production включите encryption at rest через KMS, выдавайте
минимальный RBAC-доступ и ограничьте сеть до Vault, S3 и PostgreSQL. Kubernetes
Secret без encryption at rest — base64-кодирование, не шифрование.

Используйте разные credentials для каждой БД и отдельные S3 identities для
медицинских объектов и backup bucket. Сервисам выдавайте scoped-токены Vault; root
token используйте только для bootstrap и не передавайте приложению. Backup
recipient можно хранить в кластере; приватный `age` identity — только офлайн.
Настройте ротацию, сверку восстановления и порядок аварийного доступа до ввода в
эксплуатацию.

## Production-развёртывание

Подготовьте поддерживаемый Kubernetes-кластер, внешний load balancer с доступом
по TCP 80/443, DNS-записи `portal`, `api` и `auth`, отказоустойчивые PostgreSQL,
S3-compatible storage и Vault. Подключите менеджер секретов, создайте требуемые Secret objects
и настройте NetworkPolicy, TLS для внутренних соединений и резервирование.

Установите Gateway API, Envoy Gateway и cert-manager закреплённых версий:

```bash
bash deploy/cluster-prereqs.sh
```

Скрипт использует [Gateway API](https://gateway-api.sigs.k8s.io/),
[Envoy Gateway](https://gateway.envoyproxy.io/docs/install/install-helm/) и
[cert-manager](https://cert-manager.io/docs/installation/helm/). Укажите ваш
email в `cluster-issuer.yaml`, замените `example.org` во всех файлах
`deploy/k8s/overlays/production` и задайте внешние адреса PostgreSQL, S3 и
Vault в patches слоя Storage. Для первого выпуска сертификата укажите ACME
staging endpoint `https://acme-staging-v02.api.letsencrypt.org/directory` в
`cluster-issuer.yaml`, примените overlay и проверьте HTTP-01 challenge. Затем
верните production endpoint `https://acme-v02.api.letsencrypt.org/directory`.

Разверните платформу и проверьте Gateway, маршруты и сертификат:

```bash
kubectl apply -k deploy/k8s/overlays/production
kubectl wait --for=condition=Programmed gateway/med-center-public \
  -n med-center --timeout=5m
kubectl get gateway,httproute,certificate,clusterissuer -n med-center
```

Убедитесь, что сертификат `med-center-public-tls` готов и Keycloak issuer URI
совпадает с `https://auth.<ваш-домен>/realms/clinic` во всех API.

Для контрактов API, probes, backup/restore и SLI/SLO см. README соответствующих
слоёв: [Medical](layers/medical/README.md), [Storage](layers/storage/README.md),
[Backup](layers/backup/README.md) и [Monitoring](layers/monitoring/README.md).


## VPS deployment

For the single-VPS test profile with Minikube, Gateway API, public domains and HTTPS, follow [deploy/vps/README.md](deploy/vps/README.md). It requires Ubuntu 24.04 or Debian 12, public DNS records, inbound ports 80/443, and operator-managed secrets. The local development script `deploy/minikube.sh` remains separate.
