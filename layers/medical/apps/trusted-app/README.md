# Приложение врача

## Требования для сборки из исходников

- JDK 21
- Apache Maven 3.x
- Доступ к API медицинского центра и Keycloak

Проверьте установку:

```text
java -version
mvn -version
```

Команды ниже выполняются из корня репозитория. При первом запуске Maven скачает зависимости.

## Один домен для API и входа

При сборке укажите корневой домен клиники один раз. Приложение само использует `https://api.<домен>` для API и `https://auth.<домен>/realms/clinic` для входа через Keycloak. `client_id=doctor-desktop` остаётся внутренним публичным идентификатором приложения в протоколе OIDC; он не задаётся в окружении и не является идентификатором врача. Врач определяется по пользовательскому токену Keycloak.

Для уже собранного приложения домен можно переопределить единственной переменной `MED_CENTER_DOMAIN`. При запуске из исходников без домена используются локальные адреса `http://localhost:8084` и `http://localhost:8080/realms/clinic`.

## Локальный запуск с Minikube

В двух терминалах запустите port-forward и оставьте обе команды работающими:

```bash
minikube -p med-center-vps kubectl -- port-forward -n med-center svc/sensitive-data-repository 8084:8080
```

```bash
minikube -p med-center-vps kubectl -- port-forward -n med-center svc/keycloak 8080:8080
```

Затем из корня репозитория запустите приложение:

```bash
mvn -f layers/medical/apps/trusted-app/pom.xml javafx:run
```

## Сборка для Windows, macOS и Linux

Чтобы собрать запускаемое приложение с Java и JavaFX для текущей операционной системы, выполните соответствующую команду на машине с этой ОС:

```bash
mvn -f layers/medical/apps/trusted-app/pom.xml clean javafx:jlink -Dmed.center.domain=clinic.example.org
```

Укажите корневой домен без `https://`, пути или порта. Результат появится в `layers/medical/apps/trusted-app/target/`. Архив `trusted-app.zip` содержит platform-specific runtime. Распакуйте его и запустите скрипт из папки `bin` (`trusted-app.bat` в Windows, `trusted-app` в Linux/macOS). Java устанавливать на рабочем компьютере отдельно не нужно.

Сборки платформенные: для Windows, Linux и macOS их нужно запускать на соответствующей ОС. Чтобы собрать сразу все три варианта с одним доменом, откройте GitHub Actions → **Doctor Desktop Packages** → **Run workflow**, укажите домен один раз и скачайте три артефакта после завершения workflow.

Workflow выпускает архивы запускаемого приложения, но не системные установщики MSI, DMG или DEB.
