# Запуск и эксплуатация

## Docker Compose

В корне находятся [docker-compose.yaml](../docker-compose.yaml) и [.env.example](../.env.example). Скопируйте пример в `.env` и задайте собственные значения. Compose читает этот файл при запуске; локальный запуск Java из IDE автоматически его не загружает.

| Переменная `.env` | Назначение |
| --- | --- |
| `ARTICLE_DB_PASSWORD` | Пароль `editorial` в БД `editorial_articles` |
| `USER_DB_PASSWORD` | Пароль `editorial` в БД `editorial_users` |
| `AUTH_DB_PASSWORD` | Пароль `editorial` в БД `editorial_auth` |
| `MINIO_ROOT_USER` | Пользователь MinIO, одновременно access key file-service |
| `MINIO_ROOT_PASSWORD` | Пароль MinIO, одновременно secret key file-service |
| `CORS_ALLOWED_ORIGINS` | Необязательный список разрешённых origin через запятую |
| `SPRING_MAIL_HOST` | SMTP-хост (`smtp.yandex.ru` для Яндекса, по умолчанию `mailpit` в Compose) |
| `SPRING_MAIL_PORT` | Порт SMTP (`465` для Яндекса SSL, по умолчанию `1025` для Mailpit) |
| `SPRING_MAIL_USERNAME` | Логин SMTP (полный адрес ящика, например `editorial.site@yandex.ru`) |
| `SPRING_MAIL_PASSWORD` | Пароль приложения Яндекс ID для SMTP |
| `SPRING_MAIL_SMTP_AUTH` | Включение SMTP-авторизации (`true` для Яндекса, по умолчанию `false`) |
| `SPRING_MAIL_SMTP_SSL_ENABLE` | Неявный SSL для порта `465` (`true` для Яндекса, по умолчанию `false`) |
| `SPRING_MAIL_SMTP_STARTTLS_ENABLE` | STARTTLS для порта `587` (по умолчанию `false`) |
| `SPRING_MAIL_SMTP_STARTTLS_REQUIRED` | Обязательный STARTTLS (по умолчанию `false`) |
| `MAIL_SENDER` | Адрес отправителя `From` (должен совпадать с `SPRING_MAIL_USERNAME`) |

```sh
docker compose up -d --build
docker compose ps
docker compose logs --tail 100 auth-service mail-service user-service article-service file-service
```

После запуска откройте `http://127.0.0.1:9001`, войдите в MinIO и создайте bucket `editorial-media`. Код создаёт MinIO-клиент, но не bucket. Пока bucket отсутствует, загрузка файлов завершается ошибкой.

`secrets-gen` создаёт RSA-пары в `auth_keys` и `oauth_keys`, а также OAuth client secret в `oauth_secrets`. Auth-service использует только `auth_keys`, смонтированный в `/app/keys`. OAuth-артефакты создаются, но текущие сервисы их не используют. Существующие пары сохраняются между запусками; неполная пара завершает `secrets-gen` с ошибкой.

Базы запускаются с healthcheck, сервисы с JPA применяют Flyway. `depends_on` для Kafka и MinIO не обеспечивает их полной готовности: при проблемах регистрации или файлов проверьте логи соответствующих контейнеров.

Без настроек внешнего SMTP письма перехватывает Mailpit. Откройте [http://127.0.0.1:8025](http://127.0.0.1:8025), возьмите код из письма и вызовите `POST /api/auth/verify`. Для реальной отправки задайте SMTP-переменные из `.env.example`. [Внутренний API и настройки mail-service](mail-service/README.md).

## Адреса и хранение

| Компонент | Адрес в Compose | Доступ с хоста |
| --- | --- | --- |
| Gateway | `gateway-service:8080` | `http://localhost:8080` |
| Auth / User / Article / File / Mail | `<имя-сервиса>:8080` | HTTP-порты не опубликованы |
| База статей | `postgres-articles:5432` | `localhost:5434`, БД `editorial_articles` |
| База профилей | `postgres-users:5432` | `localhost:5435`, БД `editorial_users` |
| База аккаунтов | `postgres-auth:5432` | `localhost:5436`, БД `editorial_auth` |
| Kafka | `kafka:9092` | Порт не опубликован |
| MinIO S3 | `minio:9000` | Порт не опубликован |
| MinIO console | `minio:9001` | `http://127.0.0.1:9001` |
| Mailpit UI | `mailpit:8025` | `http://127.0.0.1:8025` |
| Mailpit SMTP | `mailpit:1025` | Порт не опубликован |

Пользователь всех PostgreSQL — `editorial`. Данные сохраняются в `articles_pgdata`, `users_pgdata`, `auth_pgdata`, `kafka_data`, `minio_data`. Остановка с сохранением томов:

```sh
docker compose down
```

Резервная копия должна учитывать и базы с object key, и MinIO с самими файлами, а также ключи auth-service. Изменение пароля в `.env` само по себе не меняет пароль пользователя уже инициализированной PostgreSQL.

## Конфигурация приложений

| Сервис | Параметры |
| --- | --- |
| auth-service | `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `APP_JWT_KEYS_DIRECTORY`; `app.jwt.access-token-expiration-seconds=900` |
| user-service | Параметры datasource, `SPRING_KAFKA_BOOTSTRAP_SERVERS`, `JWT_JWK_SET_URI` |
| article-service | Параметры datasource, `JWT_JWK_SET_URI` |
| file-service | `MINIO_URL`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`; bucket задан как `minio.bucket=editorial-media` |
| mail-service | `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `SPRING_MAIL_SMTP_AUTH`, `SPRING_MAIL_SMTP_SSL_ENABLE`, `SPRING_MAIL_SMTP_STARTTLS_ENABLE`, `SPRING_MAIL_SMTP_STARTTLS_REQUIRED`, `MAIL_SENDER` |
| gateway-service | `CORS_ALLOWED_ORIGINS`, маршруты в `application.properties` |
| Все приложения | `SERVER_PORT`, в Compose равен `8080` |

`JWT_JWK_SET_URI` в Compose указывает на `http://auth-service:8080/.well-known/jwks.json`. Issuer — `editorial-auth-service`, audience — `editorial-api`.

Внутренние HTTP-адреса клиентов заданы в Java-конфигурации: article-service обращается к `http://user-service:8080` и `http://file-service:8080`, user-service — к `http://file-service:8080`, auth-service — к `http://mail-service:8080`. Маршруты gateway также используют DNS-имена Compose. Для запуска всех Java-процессов на хосте потребуются разные порты, переопределение маршрутов и адаптация этих клиентов. Kafka рекламирует `kafka:9092` и не публикует порт, поэтому текущий Compose рассчитан на запуск приложений в контейнерах.

В file-service явно не настроены multipart-лимиты Spring. Проверка размера в Java допускает до 10 MiB, но multipart-ограничения веб-сервера могут отклонить запрос раньше. Для согласования лимитов задайте `SPRING_SERVLET_MULTIPART_MAX_FILE_SIZE` и `SPRING_SERVLET_MULTIPART_MAX_REQUEST_SIZE` в окружении нужных сервисов, включая gateway и сервис, принимающий загрузку.

SMTP-таймауты соединения, чтения и записи по умолчанию равны 10000 мс. Приложение поддерживает `SPRING_MAIL_CONNECTION_TIMEOUT`, `SPRING_MAIL_TIMEOUT`, `SPRING_MAIL_WRITE_TIMEOUT`; текущий Compose не передаёт их из `.env`, поэтому для изменения нужно добавить переменные в окружение mail-service.

## Кеширование

Auth-, user- и article-service используют Caffeine в памяти каждого процесса. Redis не требуется. TTL отсчитывается от записи; перезапуск очищает кеш. Между несколькими экземплярами сервиса и между сервисами сброс не распространяется.

| Сервис | Кеш | TTL | Максимум записей |
| --- | --- | --- | --- |
| auth-service | `accountById` | 5 минут | 1000 |
| user-service | `userProfile` | 5 минут | 1000 |
| user-service | `userProfilesBatch`, `userAvatar` | 5 минут | По 500 |
| article-service | `publishedArticles` | 2 минуты | 500 |
| article-service | `articleById` | 5 минут | 1000 |
| article-service | `articleReactions`, `articleComments`, `commentReplies` | 2 минуты | По 1000 |
| article-service | `userProfilesBatch` | 5 минут | 500 |

В article-service кешируются общая лента для ролей, кроме `ADMIN`/`EDITOR`, и опубликованные статьи по ID. Изменения статей сбрасывают кеш ленты и соответствующей статьи; комментарии и реакции сбрасывают свои кеши. Изменения профиля/аватара сбрасывают кеши user-service, но не копию данных автора в article-service. Поэтому обновлённое имя или аватар может появиться в статье с задержкой из-за нескольких уровней кеширования.

Для `/api/articles` и `/api/articles/*` настроен `ShallowEtagHeaderFilter`: клиент может использовать ETag и условный GET с `If-None-Match`. Публичный ответ `GET /api/files` содержит `Cache-Control: max-age=604800, public` (7 дней); загрузка нового файла создаёт новый ключ.

## Сборка и проверки

Модули задают Java 21; Dockerfile и CI используют JDK 21. Корневой `pom.xml` отдельно содержит `maven.compiler.source/target=26`, но модули наследуются от Spring Boot, а не от корневого POM. Корень служит агрегатором шести модулей, включая mail-service.

С установленным Maven из корня:

```sh
mvn -B clean test
mvn -B -DskipTests package
```

В каждом сервисе есть Maven Wrapper. Например, в PowerShell из `article-service`:

```powershell
.\mvnw.cmd -DskipTests package
```

В Linux/macOS: `./mvnw -DskipTests package`. Для сборки нужен доступ к Maven-репозиториям или заполненный локальный кеш. Интеграционные проверки с Testcontainers требуют Docker; настройки конкретных тестов находятся в `src/test` модулей. Изменение документации не требует запуска инфраструктуры.

В `scripts` есть smoke-, security- и k6-сценарии. Они пока не полностью соответствуют Compose: smoke и k6 обращаются к JWKS через gateway, где такого маршрута нет; smoke также проверяет внешний фронтенд на порту 80, которого здесь нет. k6 не передаёт JWT, поэтому не измеряет успешное авторизованное чтение статей. Security-скрипт показывает открытые порты, а Compose действительно публикует PostgreSQL на 5434–5436. Результаты этих скриптов нужно интерпретировать с учётом конфигурации.

## CI/CD

[Workflow](../.github/workflows/deploy.yml) запускает `mvn -B clean test` на JDK 21 при push в любую ветку и при ручном запуске. Деплой выполняется после успешных тестов для `main`: автоматически при push и при ручном запуске workflow на этой ветке.

Деплой подключается по SSH, синхронизирует `~/editorial` с `origin/main`, создаёт `.env`, выполняет `docker compose build` и `docker compose up -d --remove-orphans`. Затем выводит состояния контейнеров и очищает dangling images. Это не проверка готовности API и не автоматический откат.

Используемые GitHub Secrets: `SERVER_HOST`, `SERVER_USER`, `SERVER_SSH_KEY`, необязательные `SERVER_SSH_PASSPHRASE` и `SERVER_PORT` (по умолчанию 22), три пароля БД, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, необязательный `CORS_ALLOWED_ORIGINS`, а также `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` и необязательные `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_SMTP_AUTH`, `SPRING_MAIL_SMTP_SSL_ENABLE`, `SPRING_MAIL_SMTP_STARTTLS_ENABLE`, `SPRING_MAIL_SMTP_STARTTLS_REQUIRED`, `MAIL_SENDER`. Код репозитория использует предоставленный GitHub `GITHUB_TOKEN` для синхронизации.

## Диагностика

- Аккаунт остаётся `AWAIT_VERIFICATION`: сначала подтвердите email через `/api/auth/verify`; создание профиля ещё не запущено. [Подтверждение почты](auth-service/README.md#подтверждение-почты).
- Письмо не пришло: проверьте Mailpit при локальном запуске, затем логи mail-service/auth-service, SMTP-реквизиты, TLS и адрес `From`. `500 CODE_NOT_SENT` не означает, что регистрация откатилась. Для повторной отправки используется `/api/auth/resend` с интервалом 60 секунд; повторный `/register` требует 20 минут после последней отправки.
- `403 TIMED_OUT`: действует блокировка попыток на 10 минут либо не прошёл интервал до повторной отправки/регистрации. `400 CODE_NOT_SENT` означает исчерпание попыток, а `500` с тем же кодом — ошибку почтового вызова.
- Аккаунт остаётся `PENDING`: email подтверждён; проверьте Kafka, логи auth/user и их таблицы `outbox_events`. [События регистрации](auth-service/README.md#создание-профиля-через-kafka).
- `401` после входа: проверьте `exp`, issuer/audience JWT и доступность JWKS внутри сети Compose.
- `403` при работе со статьёй: проверьте роль в JWT, владельца и статус. Изменение роли не меняет уже выданный токен.
- Ошибка загрузки: проверьте bucket, реквизиты MinIO, MIME и размер файла, а также multipart-лимиты.
- Нет имён авторов: проверьте внутренний batch API user-service; article-service допускает ответ без данных профиля.
- Старое имя, аватар или содержимое после обновления: учитывайте [локальные кеши](#кеширование) и браузерный кеш файлов.
- Flyway сообщает несовпадение checksum: сравните применённую миграцию с файлом в репозитории. Изменения уже существующей схемы оформляйте новой миграцией; V5/V6 auth-service отвечают за верификацию и nullable `timeout_until` без default.

Планировщика удаления неподтверждённых аккаунтов и очереди повторной отправки писем в текущем коде нет. Действующие планировщики auth/user публикуют события outbox в Kafka.

Не все сервисные ошибки имеют общий JSON-формат. Точные обработанные статусы приведены в документации каждого сервиса.
