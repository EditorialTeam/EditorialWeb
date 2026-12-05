# EditorialWeb

Бэкенд редакционной системы с регистрацией, подтверждением почты и восстановлением пароля, профилями и аватарами, статьями и изображениями, комментариями, реакциями и очередью модерации.

- [Документация всех сервисов и API](editorial-docs/README.md)
- [Запуск, конфигурация, сборка и деплой](editorial-docs/operations.md)

## Сервисы

| Модуль | Назначение |
| --- | --- |
| [gateway-service](editorial-docs/gateway-service/README.md) | Единая HTTP-точка входа и CORS |
| [auth-service](editorial-docs/auth-service/README.md) | Аккаунты, подтверждение почты, восстановление пароля, JWT, refresh tokens, роли и очистка неподтверждённых регистраций |
| [mail-service](editorial-docs/mail-service/README.md) | Отправка кодов подтверждения через SMTP |
| [user-service](editorial-docs/user-service/README.md) | Профили, аватары и внутренний пакетный API профилей |
| [article-service](editorial-docs/article-service/README.md) | Статьи, модерация, комментарии, реакции, обложки и изображения |
| [file-service](editorial-docs/file-service/README.md) | Загрузка, скачивание и удаление изображений в MinIO |

Шесть сервисов написаны на Java / Spring Boot. Аккаунты, профили и статьи используют отдельные PostgreSQL и миграции Flyway. Kafka передаёт события создания профиля после подтверждения почты, MinIO хранит изображения. Auth-, user- и article-service используют локальные Caffeine-кеши. Dockerfile сервисов используют JDK/JRE 21.

## Локальный запуск

Нужны Docker Engine или Docker Desktop и Docker Compose v2. Из корня проекта скопируйте `.env.example` в `.env` и замените примеры паролей и реквизитов MinIO.

```dotenv
ARTICLE_DB_PASSWORD=<пароль базы статей>
USER_DB_PASSWORD=<пароль базы профилей>
AUTH_DB_PASSWORD=<пароль базы аккаунтов>
MINIO_ROOT_USER=<логин MinIO>
MINIO_ROOT_PASSWORD=<пароль MinIO>
```

Соберите и запустите сервисы через Docker Compose.

```sh
docker compose up -d --build
docker compose ps
```

Gateway принимает запросы на [http://localhost:8080](http://localhost:8080). Консоль MinIO доступна на [http://127.0.0.1:9001](http://127.0.0.1:9001): войдите с реквизитами из `.env` и создайте bucket `editorial-media`.

Письма по умолчанию перехватываются локальным Mailpit и доступны на [http://127.0.0.1:8025](http://127.0.0.1:8025). Реальным получателям они не отправляются. Для внешнего SMTP в `.env.example` есть настройки Яндекс Почты; [параметры mail-service](editorial-docs/mail-service/README.md#smtp-и-локальная-почта) описаны отдельно.

JWT выдаёт auth-service, а user-service и article-service проверяют их по публичным ключам auth-service. Другие HTTP-порты приложений на хост не опубликованы.

Сервис `secrets-gen` создаёт ключи auth-service в томе `auth_keys`, а сервисы с PostgreSQL применяют миграции Flyway при запуске. Kafka используется для создания профиля и активации аккаунта. Имена авторов статей и комментариев article-service получает по внутреннему HTTP API user-service.

## Регистрация и вход

Без регистрации доступны список опубликованных статей, опубликованная статья по ID, её комментарии и ответы, а также профили пользователей по `GET /api/users/{accountId}`. Для гостя переданный фильтр статуса не открывает черновики. Личные `/api/articles/my`, `/api/users/me`, операции записи и административные методы требуют авторизации.

1. Вызовите `POST /api/auth/register` с `username`, `email`, `password` и `displayName`. Аккаунт создаётся с ролью `USER` в статусе `AWAIT_VERIFICATION`. Ответ — `200` без тела; код в HTTP-ответ не попадает.
2. Найдите шестизначный код в письме через Mailpit или свой почтовый ящик при настроенном SMTP. Код действует 15 минут.
3. Вызовите `POST /api/auth/verify` с `email` и строковым `emailCode`. Успешный ответ — `204`; аккаунт переходит в `PENDING`, запускается создание профиля через Kafka.
4. После перехода в `ACTIVE` вызовите `POST /api/auth/login` с email и паролем. Ответ содержит access token и refresh token. Для защищённых запросов передавайте `Authorization: Bearer <accessToken>`.

Пример тела регистрации:

```json
{
  "username": "ivan",
  "email": "ivan@example.com",
  "password": "example-password",
  "displayName": "Иван Иванов"
}
```

Повторная отправка доступна через `POST /api/auth/resend` с `email` не раньше чем через 60 секунд после последней отправки. Лимиты попыток, блокировки и повторная регистрация описаны в [подтверждении почты](editorial-docs/auth-service/README.md#подтверждение-почты). Cleanup запускается с интервалом 5 минут после завершения предыдущего прохода и удаляет аккаунты `AWAIT_VERIFICATION`, если после последней отправки кода прошло больше часа.

Назначение ролей и блокировка аккаунтов описаны в [разделе управления аккаунтами](editorial-docs/auth-service/README.md#управление-аккаунтами).

## Восстановление пароля

Для активного аккаунта запросите код через `POST /api/auth/forgotten-password-send` с `email`, затем вызовите `POST /api/auth/verify-password` с `email`, строковым `emailCode` и новым `password`. При необходимости повторно отправьте код через `POST /api/auth/resend-password-verification`. JWT для этих методов не требуется.

Код действует 15 минут; повторная отправка доступна через 60 секунд. После успешной смены пароля код и все refresh-токены аккаунта удаляются. [Форматы запросов, ограничения и ошибки](editorial-docs/auth-service/README.md#восстановление-пароля).

## Проверки и диагностика

Для запуска тестов нужны JDK 21, Maven и Docker для PostgreSQL в Testcontainers. Из корня проекта:

```sh
mvn -B clean test
```

В случае ошибки проверьте логи соответствующего сервиса.

```sh
docker compose logs --tail 100 gateway-service auth-service mail-service user-service article-service file-service
```

Полные переменные окружения, адреса баз, команды сборки описаны в [инструкции эксплуатации](editorial-docs/operations.md). Репозиторий содержит backend-сервисы и конфигурацию инфраструктуры.
