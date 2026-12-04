# user-service API

Профиль текущего пользователя доступен через gateway по адресу `http://localhost:8080/api/users/me`. В сети Compose сервис доступен по адресу `http://user-service:8080`.

Публичный профиль доступен без JWT по `GET /api/users/{accountId}`, где `accountId` — числовой ID аккаунта. Возвращаются `username`, `displayName`, `createdAt`, `accountId`, `profileDescription` и `avatarObjectKey`; email, пароль и токены в ответ не входят. Для отсутствующего профиля возвращается `404 USER_NOT_FOUND`.

Методы `/api/users/me` требуют `Authorization: Bearer <accessToken>` от auth-service. User-service определяет аккаунт по `sub` токена.

| Метод | Путь | Успешный ответ |
| --- | --- | --- |
| GET | `/api/users/{accountId}` | `200`, публичный профиль без JWT |
| GET | `/api/users/me` | `200` с тегом, отображаемым именем, датой создания, ID аккаунта и описанием |
| PATCH | `/api/users/me` | `200` с текущими значениями отображаемого имени и описания |
| POST | `/api/users/me/avatar` | `200`, `{"objectKey":"..."}` |
| GET | `/api/users/me/avatar` | `200`, байты изображения с `Content-Type` |

## Чтение профиля

Пример ответа на `GET /api/users/{accountId}` или `GET /api/users/me` сразу после активации аккаунта с `displayName`, указанным при регистрации.

```json
{
  "username": "ivan",
  "displayName": "Иван Иванов",
  "createdAt": "2026-11-05T12:00:00Z",
  "accountId": 7,
  "profileDescription": null,
  "avatarObjectKey": null
}
```

## Редактирование профиля

Для `PATCH /api/users/me` укажите `Content-Type: application/json` и передайте одно или оба поля.

```json
{
  "displayName": "Иван Иванов",
  "profileDescription": "Пишу о разработке."
}
```

Ответ содержит `displayName` и `profileDescription` после обновления. Оба поля также входят в ответ чтения профиля и в список профилей. Переданная строка сохраняется, в том числе пустая. Отсутствующее поле и явный `null` означают пропуск обновления этого поля.

## Аватар

`POST /api/users/me/avatar` принимает `multipart/form-data` с частью `file`. Аккаунт определяется по JWT, категория `AVATAR` выставляется сервисом. Повторная загрузка заменяет `avatarObjectKey` профиля, прежний файл удаляется после коммита БД.

```sh
curl -X POST "http://localhost:8080/api/users/me/avatar" -H "Authorization: Bearer <accessToken>" -F "file=@avatar.png"
```

В PowerShell используйте `curl.exe`. Ответ содержит ключ вида `avatars/7/<uuid>.png`. Он также входит в `GET /api/users/me`, административный список и внутренний batch API. Чтобы получить бинарное изображение текущего пользователя, вызовите `GET /api/users/me/avatar` с JWT. Известный ключ можно скачать через [публичный файловый API](../file-service/README.md).

File-service принимает JPEG, PNG, GIF и WebP, определяет MIME по содержимому и проверяет размер до 10 MiB. На HTTP-запрос также влияют multipart-лимиты приложений. Отдельные методы удаления аватара или чтения аватара другого аккаунта в user-service не реализованы.

Если аватар не задан или ответ скачивания не содержит тела, сервис возвращает `404 AVATAR_NOT_FOUND`. HTTP-ошибка загрузки или скачивания в клиенте преобразуется в `500 UPLOAD_ERROR`; при ошибке загрузки прежний ключ профиля сохраняется. Пустое тело ответа загрузки и пустой `objectKey` отдельно не обрабатываются как корректная ошибка API. Сбой удаления прежнего файла только логируется; гарантированной повторной попытки нет.

## Управление профилями

| Метод | Путь | Доступ | Ответ `200` |
| --- | --- | --- | --- |
| GET | `/api/admin/users` | JWT с ролью `ADMIN` | Страница профилей |
| PATCH | `/api/admin/users/{accountId}` | JWT с ролью `ADMIN` | Текущие `displayName` и `profileDescription` указанного аккаунта |

Список принимает `page` (по умолчанию 0) и `size` (по умолчанию 20). Номер страницы отсчитывается от 0, размер — от 1 до 100. Профили сортируются по возрастанию внутреннего ID. Ответ представляет собой Spring Data `Page`, элементы в `content` имеют тот же формат, что ответ `GET /api/users/me`.

PATCH ищет профиль по ID аккаунта, переданному в пути. Тело и результат совпадают с `PATCH /api/users/me`.

## Внутренний API профилей

Article-service получает отображаемые имена авторов статей и комментариев через `POST http://user-service:8080/api/internal/users/batch`. В текущей конфигурации user-service этот маршрут доступен с `permitAll()`. Gateway маршрутизирует внешние запросы к профилям по префиксам `/api/users/**` и `/api/admin/users/**`, внутренний API вызывается напрямую в сети Compose.

Тело содержит набор ID аккаунтов.

```json
{
  "accountIds": [7, 8]
}
```

Успешный ответ имеет статус `200` и содержит массив найденных профилей.

```json
[
  {"accountId": 7, "displayName": "Иван Иванов", "avatarObjectKey": "avatars/7/example.png"},
  {"accountId": 8, "displayName": null, "avatarObjectKey": null}
]
```

Профиль с незаполненным именем возвращается с `displayName: null`. Отсутствующие профили пропускаются. Порядок элементов задаётся результатом выборки, сопоставлять их с запросом нужно по `accountId`.

## Поля и миграции

| Поле | Назначение |
| --- | --- |
| `username` | Обязательный тег, полученный от auth-service при регистрации. В базе профилей хранится как `TEXT` без ограничения длины. |
| `displayName` | Отображаемое имя, например ФИО. При создании берётся из отдельного поля события регистрации. Для старых профилей может быть `null`. |
| `profileDescription` | Описание профиля. При создании профиля имеет значение `null`. |
| `avatarObjectKey` | Ключ объекта MinIO, изначально `null`. Сами байты в БД не хранятся. |

Flyway применяет [V4](../../user-service/src/main/resources/db/migration/V4__split_username_and_display_name.sql), которая переносит прежние значения `display_name` в `username` и добавляет новую колонку для отображаемого имени. [V5](../../user-service/src/main/resources/db/migration/V5__add_profile_description.sql) добавляет nullable-колонку `profile_description` типа `TEXT`.

[V6](../../user-service/src/main/resources/db/migration/V6__add_avatar_object_key.sql) добавляет колонку ключа аватара. Профиль создаётся по [событию Kafka](../auth-service/README.md#создание-профиля-через-kafka). После записи профиля user-service отправляет подтверждение для активации аккаунта.

Профиль создаётся после подтверждения почты в auth-service. Событие `PROFILE_CREATION_REQUESTS` содержит отдельные `username` и `displayName`; подмена одного поля другим через JSON-псевдоним больше не задана.

## Кеширование

Профиль по ID аккаунта, batch-выборка профилей и ответ с аватаром кешируются в памяти процесса на 5 минут. Редактирование профиля сбрасывает его запись и batch-кеш; загрузка аватара также сбрасывает кеш аватара. Создание профиля сбрасывает batch-кеш. Кеши article-service и других экземпляров user-service при этом не сбрасываются. [Параметры кеширования](../operations.md#кеширование).

## Ошибки

| HTTP | Причина |
| --- | --- |
| 400 | Параметры пагинации не прошли проверку; код `VALIDATION_ERROR` |
| 401 | JWT отсутствует или не прошёл проверку |
| 403 | JWT прошёл проверку, но для административного маршрута требуется `ADMIN` |
| 404 | Профиль аккаунта не найден. Код ошибки `USER_NOT_FOUND`. |
| 404 | Аватар отсутствует или ответ не содержит изображения. Код `AVATAR_NOT_FOUND`. |
| 500 | Ошибка HTTP-запроса загрузки или скачивания файла. Код `UPLOAD_ERROR`. |

```json
{
  "code": "USER_NOT_FOUND",
  "message": "User profile couldn't be found",
  "errors": null
}
```
