# Приложение врача

## Требования

- JDK 21 (именно JDK, не только JRE)
- Apache Maven 3.x
- Доступ к API медицинского центра и Keycloak

Проверить установку:

```text
java -version
mvn -version
```

Команды ниже запускаются из корня репозитория. При первом запуске Maven скачает зависимости.

## Запуск из исходников

Задайте адрес API и издателя Keycloak. По умолчанию приложение использует `http://localhost:8084` и `http://localhost:8080/realms/clinic`.

### Windows PowerShell

```powershell
$env:MED_CENTER_API_URL = 'http://localhost:8084'
$env:MED_CENTER_OIDC_ISSUER = 'http://localhost:8080/realms/clinic'
$env:MED_CENTER_OIDC_CLIENT_ID = 'doctor-desktop'
mvn -f layers/medical/apps/trusted-app/pom.xml javafx:run
```

### Linux и macOS

```bash
export MED_CENTER_API_URL='http://localhost:8084'
export MED_CENTER_OIDC_ISSUER='http://localhost:8080/realms/clinic'
export MED_CENTER_OIDC_CLIENT_ID='doctor-desktop'
mvn -f layers/medical/apps/trusted-app/pom.xml javafx:run
```

Убедитесь, что адреса доступны с компьютера, где запущено приложение. Клиент Keycloak `doctor-desktop` должен быть настроен как публичный OIDC-клиент с PKCE S256 и loopback redirect `http://127.0.0.1:18473/callback`.

## Сборка приложения для своей ОС

JavaFX собирает runtime для той операционной системы, на которой запущен Maven. Для Windows, Linux и macOS выполните команду отдельно на машине с соответствующей ОС или в CI runner этой ОС:

```text
mvn -f layers/medical/apps/trusted-app/pom.xml clean javafx:jlink
```

Готовый runtime и архив появятся в `layers/medical/apps/trusted-app/target/`:

- Windows: `trusted-app\bin\trusted-app.bat` и `trusted-app.zip`
- Linux и macOS: `trusted-app/bin/trusted-app` и `trusted-app.zip`

Распакуйте архив на целевой машине и запустите приложение из каталога `bin`. В runtime уже включены Java и JavaFX; отдельно устанавливать их на рабочем компьютере не нужно. Адреса API и Keycloak задаются переменными окружения перед запуском. Архив платформенный: соберите отдельный экземпляр на Windows, Linux и macOS.

Команда создаёт запускаемый runtime, но не установщик MSI, DMG или DEB. Для установки через системный пакет нужен отдельный шаг упаковки.
