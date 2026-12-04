# article-service API

Через gateway запросы идут на `http://localhost:8080`. Внутренний адрес сервиса в Compose — `http://article-service:8080`. Все маршруты ниже требуют `Authorization: Bearer <accessToken>` от auth-service. Сервис берёт ID аккаунта из `sub`, роль — из `role`.

| Метод | Путь | Доступ по текущему коду | Успешный ответ |
| --- | --- | --- | --- |
| GET | `/api/articles` | `USER` и `AUTHOR` видят только `PUBLISHED`. `EDITOR` и `ADMIN` могут выбирать статус | `200`, страница статей |
| GET | `/api/articles/my` | Любая роль с токеном. Только статьи своего аккаунта | `200`, страница статей |
| GET | `/api/articles/{id}` | `PUBLISHED` доступен всем с токеном. `ADMIN` видит любую статью, `AUTHOR` — свою в любом статусе, `EDITOR` — также `PENDING_REVIEW` | `200`, статья |
| POST | `/api/articles` | `AUTHOR`, `EDITOR`, `ADMIN`. Создаёт статью со своим ID аккаунта | `201`, статья в `DRAFT` |
| PUT, PATCH | `/api/articles/{id}` | `AUTHOR` для своих `DRAFT` и `REJECTED`. `EDITOR` и `ADMIN` для любых `DRAFT`, `REJECTED` и `PENDING_REVIEW` | `200`, обновлённая статья |
| DELETE | `/api/articles/{id}` | `AUTHOR` для своих статей вне `PENDING_REVIEW`. `EDITOR` и `ADMIN` для любых статей | `204` |
| POST | `/api/articles/{id}/submit` | `AUTHOR`, `EDITOR` или `ADMIN`. Аккаунт должен владеть статьёй | `204` |
| POST | `/api/articles/{id}/withdraw-from-review` | `AUTHOR`, `EDITOR` или `ADMIN`. Владелец — для своей статьи, `EDITOR` и `ADMIN` — для любой; требуется `PENDING_REVIEW` | `204` |
| POST | `/api/articles/{id}/archive` | `AUTHOR` для своей статьи, `EDITOR` и `ADMIN` для любой | `204` |
| GET | `/api/editor/articles` | `EDITOR` и `ADMIN` | `200`, страница статей в `PENDING_REVIEW` |
| POST | `/api/editor/articles/{id}/moderate` | `EDITOR` и `ADMIN` | `204` |

## Список статей

`GET /api/articles` сортирует статьи по возрастанию `id`.

| Параметр | По умолчанию | Назначение |
| --- | --- | --- |
| `page` | `0` | Номер страницы от 0 |
| `size` | `20` | Размер страницы от 1 до 100 |
| `status` | `PUBLISHED` для `USER`/`AUTHOR`; любой для `EDITOR`/`ADMIN` | Точное значение `DRAFT`, `PENDING_REVIEW`, `PUBLISHED`, `REJECTED` или `ARCHIVED`; выбор статуса учитывается только для `EDITOR`/`ADMIN` |
| `authorAccountId` | Любой автор | Числовой ID аккаунта автора |

Для `USER` и `AUTHOR` сервис принудительно использует `PUBLISHED`, даже если передан другой статус. `EDITOR` и `ADMIN` могут передать `status=PUBLISHED` для опубликованной ленты, другой статус для фильтрации или не задавать его для всех статусов. Фильтр `authorAccountId` применяется вместе с итоговым статусом. Собственные черновики автор получает через `/api/articles/my` или чтение по ID.

`GET /api/articles/my` фильтрует по `sub` и сортирует по времени создания от старых статей к новым. `GET /api/editor/articles` выбирает только `PENDING_REVIEW` и сортирует по времени создания, затем по `id`. Для обоих списков `page` и `size` по умолчанию равны `0` и `20`. Во всех трёх списках требуется `page >= 0` и `size` от 1 до 100.

Списки возвращают Spring Data `Page`. Массив `content` содержит статьи, а поля `number`, `size`, `totalElements` и `totalPages` описывают пагинацию.

## Тело запроса

Для создания через `POST` и полного обновления через `PUT` передайте оба поля.

```json
{
  "title": "Заголовок",
  "content": "Текст статьи"
}
```

`title` должен содержать до 200 символов. Оба поля обязательны и должны содержать хотя бы один непробельный символ. Сервис присваивает автора при создании статьи.

Для `PATCH` можно передать одно или оба поля. Отсутствующее поле и явный `null` сохраняют предыдущее значение. Для переданного `title` требуется от 1 до 200 символов, для `content` — хотя бы один символ. Строки из пробелов проходят проверку `PATCH`. Пустой объект `{}` допустим и обновляет внутреннее поле `updatedAt` без изменения текста.

## Редакционный цикл

| Операция | Исходный статус | Результат |
| --- | --- | --- |
| Создание | — | `DRAFT` |
| `submit` | `DRAFT`, `REJECTED` или `ARCHIVED` | `PENDING_REVIEW`. Прежняя причина отклонения сбрасывается |
| `moderate?decision=APPROVED` | `PENDING_REVIEW` | `PUBLISHED`. Сервис записывает время публикации и сбрасывает причину отклонения |
| `moderate?decision=REJECTED` | `PENDING_REVIEW` | `REJECTED`. Сервис сохраняет переданную причину |
| `archive` | `PUBLISHED` | `ARCHIVED` |
| `withdraw-from-review` | `PENDING_REVIEW` | `DRAFT`, если проверка доступа из таблицы пройдена |

`submit`, `archive` и `withdraw-from-review` не требуют тела запроса. Для модерации передайте `decision` в строке запроса. При отклонении можно передать тело с причиной, например `{"rejectionReason":"Добавьте ссылки на источники"}`. Тело и причина необязательны.

## Ответ со статьёй

`GET /api/articles` и `GET /api/articles/{id}` возвращают `GetArticlesResponse`. В общем списке объекты находятся в `content`.

```json
{
  "articleId": 1,
  "title": "Заголовок",
  "content": "Текст статьи",
  "coverObjectKey": "covers/1/example.png",
  "authorInfo": {
    "7": {
      "displayName": "Иван Иванов",
      "avatarObjectKey": "avatars/7/example.png"
    }
  },
  "status": "PUBLISHED",
  "createdAt": "2026-11-12T10:00:00Z",
  "publishedAt": "2026-11-12T11:00:00Z",
  "rejectionReason": ""
}
```

`authorInfo` — объект, ключом которого является строковый ID аккаунта автора. Значение содержит `displayName` и `avatarObjectKey`. Фильтр общего списка называется `authorAccountId`. Поля `publishedAt` и `coverObjectKey` могут содержать `null`. `rejectionReason` содержит причину отклонения, пустую строку после сброса или `null`. Поля `authorId` и `authorDisplayName` в этом DTO отсутствуют.

Имена авторов article-service получает у user-service через `POST /api/internal/users/batch`. Для страницы списка собирается набор уникальных ID авторов и выполняется один пакетный запрос. При получении статьи по ID передаётся ID аккаунта её автора. Запрос идёт напрямую на `http://user-service:8080`.

Если профиль отсутствует или запрос завершается ошибкой `RestClientException`, значение по ID автора в `authorInfo` равно `null`, например `{"7":null}`. Если профиль найден, отдельные поля имени и аватара могут быть `null`. При пустом наборе ID запрос к user-service пропускается. [Внутренний API профилей](../user-service/README.md#внутренний-api-профилей)

`GET /api/articles/my`, `GET /api/editor/articles`, создание и обновление возвращают `Article` со следующими полями.

```json
{
  "id": 1,
  "title": "Заголовок",
  "content": "Текст статьи",
  "authorAccountId": 7,
  "status": "DRAFT",
  "createdAt": "2026-11-12T10:00:00Z",
  "updatedAt": null,
  "publishedAt": null,
  "coverObjectKey": null,
  "rejectionReason": null
}
```

При создании сервис записывает `createdAt`, при `PUT` и `PATCH` — `updatedAt`, при одобрении — `publishedAt`. Причина отклонения доступна в `rejectionReason` как у сущности `Article`, так и у `GetArticlesResponse`.

## Обложка и изображения статьи

Базовый путь — `/api/articles/file`. Для всех методов нужен JWT. Изменения разрешены `AUTHOR` для своей статьи в `DRAFT` или `REJECTED`, а `EDITOR` и `ADMIN` — для любой статьи в `DRAFT`, `REJECTED` или `PENDING_REVIEW`. Изменять обложку и изображения в `PUBLISHED` и `ARCHIVED` нельзя. Автор не может менять их во время модерации.

| Метод | Путь | Запрос | Успешный ответ |
| --- | --- | --- | --- |
| POST | `/api/articles/file/{articleId}` | Multipart: `file`; параметр `category=COVER` или `ARTICLE_IMAGE` | `200`, `{"objectKey":"..."}` |
| GET | `/api/articles/file/{articleId}` | Без тела | `200`, массив `id` и `objectKey` |
| PUT | `/api/articles/file/{articleId}/{imageId}` | Multipart: `file`, без `category` | `200`, `{"objectKey":"..."}` |
| DELETE | `/api/articles/file/{articleId}/{imageId}` | Без тела | `200`, без тела |

GET использует те же правила видимости, что чтение статьи по ID: опубликованная статья доступна всем с JWT; `ADMIN` видит любую, `AUTHOR` — свою, `EDITOR` — также `PENDING_REVIEW`. Для существующей доступной статьи без изображений ответ — `[]`. Пагинация и сортировка списка не заданы.

POST с `COVER` заменяет `coverObjectKey` статьи. POST с `ARTICLE_IMAGE` создаёт отдельную запись в `article_images`. Обложка не входит в список изображений. Её ключ есть и в ответах с сущностью `Article`, и в `GetArticlesResponse` общего списка и чтения по ID.

Пример загрузки изображения (в PowerShell используйте `curl.exe`):

```sh
curl -X POST "http://localhost:8080/api/articles/file/1?category=ARTICLE_IMAGE" -H "Authorization: Bearer <accessToken>" -F "file=@image.png"
```

Получите ID изображения через GET:

```json
[
  {"id": 10, "objectKey": "articles/1/example.png"}
]
```

Замена файла сохраняет ID записи:

```sh
curl -X PUT "http://localhost:8080/api/articles/file/1/10" -H "Authorization: Bearer <accessToken>" -F "file=@replacement.png"
curl -X DELETE "http://localhost:8080/api/articles/file/1/10" -H "Authorization: Bearer <accessToken>"
```

`imageId` должен принадлежать указанной статье, иначе возвращается `403`. Отсутствующая статья или изображение — `404 NOT_FOUND`, если запрос прошёл предшествующие проверки доступа. PUT/DELETE предназначены для `ARTICLE_IMAGE`; отдельного удаления обложки нет.

Байты изображения скачиваются через [file-service](../file-service/README.md): `GET /api/files?key=...`, ключ нужно URL-кодировать. Допускаются JPEG, PNG, GIF и WebP, тип определяется по содержимому. Сервисная проверка допускает до 10 MiB, фактический HTTP-лимит также зависит от multipart-настроек приложений.

При неудачной загрузке прежний ключ сохраняется. Неверный файл или категория дают `400 INVALID_FILE_REQUEST`, сбой обращения к file-service или пустой ключ в его ответе — `502 FILE_UPLOAD_FAILED`. При замене обложки/изображения и удалении изображения старый файл удаляется после коммита БД.

Файловое хранилище не участвует в транзакции PostgreSQL: откат после загрузки может оставить файл без записи. Ошибка удаления файла только логируется, гарантированной повторной попытки нет. Удаление статьи каскадно удаляет строки `article_images`, но не сами объекты MinIO. Миграции: [V8](../../article-service/src/main/resources/db/migration/V8__add_cover_object_key.sql), [V9](../../article-service/src/main/resources/db/migration/V9__create_article_images.sql).

## Комментарии

Комментарии обслуживает article-service через тот же gateway. Для всех запросов нужен `Authorization: Bearer <accessToken>`.

| Метод | Путь | Доступ | Успешный ответ |
| --- | --- | --- | --- |
| POST | `/api/articles/{articleId}/comments` | Любая роль с JWT. Статья должна быть в `PUBLISHED` | `201`, `GetCommentsResponse` |
| GET | `/api/articles/{articleId}/comments` | Любая роль с действительным JWT | `200`, страница корневых комментариев |
| GET | `/api/articles/{articleId}/comments/{rootCommentId}/replies` | Любая роль с действительным JWT | `200`, страница непосредственных ответов |
| PATCH | `/api/articles/{articleId}/comments/{commentId}` | Любая роль с JWT. Текст меняется только у автора комментария | `200`, объект с текущим `content` |
| DELETE | `/api/articles/{articleId}/comments/{commentId}` | Любая роль с JWT. Дополнительные условия приведены ниже | `204` |

### Создание комментария и ответа

Корневой комментарий создаётся без `parentId` или с `parentId: null`.

```json
{
  "content": "Спасибо за статью!",
  "parentId": null
}
```

Для ответа передайте ID существующего комментария этой статьи.

```json
{
  "content": "Поддерживаю",
  "parentId": 15
}
```

`content` обязателен, содержит хотя бы один непробельный символ и имеет длину до 5000 символов. Автор определяется по `sub` токена. Родитель должен принадлежать указанной статье и иметь `deleted: false`. Уровень вложенности отдельно не ограничен.

Ответ создания содержит данные сохранённого комментария. Для корневого комментария `parentId` равен `null`, для ответа — ID непосредственного родителя. Поле `authorDisplayName` при создании возвращается как пустая строка.

### Чтение комментариев

`GET /api/articles/{articleId}/comments` выбирает комментарии с `parentId: null`. Маршрут `replies` выбирает непосредственных потомков указанного комментария. Параметр пути называется `rootCommentId`, но запрос может использовать ID любого родителя.

Оба списка принимают `page` от 0 и `size` от 1 до 100, по умолчанию `0` и `20`. Сортировка идёт по `createdAt` от новых к старым, затем по `id` по возрастанию.

Ответ представляет собой Spring Data `Page` с элементами `GetCommentsResponse` в `content`.

```json
{
  "id": 16,
  "articleId": 1,
  "parentId": 15,
  "authorAccountId": 7,
  "authorDisplayName": "Иван Иванов",
  "content": "Поддерживаю",
  "createdAt": "2026-11-14T10:00:00Z",
  "updatedAt": null,
  "deleted": false
}
```

Имена авторов списков запрашиваются пакетно у user-service через внутренний API профилей. При отсутствии имени или ошибке получения профилей `authorDisplayName` равен `null`.

Чтение списков фильтрует записи по ID статьи и родителя. Статус статьи и правила доступа к статье по ID здесь отдельно не проверяются. Для отсутствующей статьи или родителя возвращается пустая страница. Удалённые комментарии включаются в списки с `deleted: true`.

### Редактирование и удаление

`PATCH` принимает объект с `content`.

```json
{
  "content": "Уточнённый текст"
}
```

Текст меняется, если `sub` совпадает с `authorAccountId` комментария и `content` отличается от `null`. В текущем контроллере `PATCH` проверка длины и непустого текста отсутствует. Если запрос делает другой пользователь или поле пропущено / равно `null`, сервис возвращает `403 NOT_ENOUGH_RIGHTS`.

Удаление выполняется логически. Сервис устанавливает `deleted: true` и заменяет текст на `This comment was deleted :(`. Запись и ответы на неё сохраняются.

| Роль | Условие удаления в сервисе |
| --- | --- |
| `ADMIN` | Любой комментарий указанной статьи |
| `AUTHOR` | Аккаунт владеет статьёй, к которой относится комментарий |
| `EDITOR` | Аккаунт является автором комментария |
| `USER` | Аккаунт является автором комментария |

При невыполнении условия удаления сервис возвращает `204` без изменения комментария. Проверки публикации статьи для редактирования и удаления отсутствуют. Комментарий должен принадлежать статье из пути и иметь `deleted: false`, иначе возвращается `409 ILLEGAL_COMMENT_STATE`.

### Текущее поведение дат и хранения

`createdAt` заполняется при создании. До первого редактирования `updatedAt` равен `null`. Когда автор передаёт отличное от `null` поле `content`, сервис сохраняет текст и записывает текущее время в `updatedAt`. Логическое удаление сохраняет прежнее значение `updatedAt`.

[Миграция V4](../../article-service/src/main/resources/db/migration/V4__create_comments.sql) создаёт таблицу `comments` со связями на статью и родительский комментарий, а также индексами по статье, родителю и автору. [V6](../../article-service/src/main/resources/db/migration/V6__comments_on_delete.sql) добавляет `ON DELETE CASCADE` для связи комментариев со статьёй.

## Реакции на статьи

| Метод | Путь | Доступ | Успешный ответ |
| --- | --- | --- | --- |
| PUT | `/api/articles/{articleId}/reactions` | Любая роль с действительным JWT | `200`, установленный тип реакции |
| DELETE | `/api/articles/{articleId}/reactions` | Любая роль с действительным JWT | `204` |
| GET | `/api/articles/{articleId}/reactions` | Любая роль с действительным JWT | `200`, счётчики реакций |

Статья должна существовать. Для `PUT` требуется `PUBLISHED`, иначе возвращается `409 INCORRECT_ARTICLE_STATUS`. Для `GET` и `DELETE` статус публикации и правила видимости статьи по ID отдельно не проверяются. Для `PUT` и `DELETE` аккаунт определяется по `sub` токена.

### Установка и замена реакции

Передайте в `PUT` тип реакции в поле `reactionType`.

```json
{
  "reactionType": "LIKE"
}
```

Допустимы точные значения `LIKE`, `DISLIKE`, `MELTING`, `MINDBLOWN`, `CRYING`, `THINKING`, `HOT`, `FIRE` и `FROZEN`. Регистр имеет значение.

Если реакции этого аккаунта на статью ещё нет, создаётся запись. Если она уже существует, сервис заменяет её тип. Повторная установка того же типа сохраняет реакцию. Пример ответа на `PUT` приведён ниже.

```json
{
  "reactionType": "LIKE"
}
```

Неизвестная строка приводит к `400 UNKNOWN_REACTION`. Поле `reactionType` требуется для работы сервиса, но проверка отсутствующего поля или явного `null` в текущем запросе не задана.

### Получение счётчиков и удаление

`GET` возвращает объект `GetReactions` с количеством реакций каждого представленного типа.

```json
{
  "reactions": {
    "LIKE": 12,
    "THINKING": 2
  }
}
```

Типы с нулевым количеством пропускаются. Если реакций нет, ответ имеет вид `{"reactions":{}}`.

`DELETE` удаляет реакцию текущего аккаунта на указанную статью. Если такой реакции нет, возвращается `404 NOT_FOUND`. Тело запроса не требуется.

[Миграция V5](../../article-service/src/main/resources/db/migration/V5__create_reactions.sql) создаёт таблицу `reactions` с уникальной парой `(article_id, author_account_id)`, внешним ключом на статью и индексом по `article_id`. У аккаунта может быть одна реакция на статью. [V10](../../article-service/src/main/resources/db/migration/V10__reactions_fk_fix.sql) исправляет ошибочно добавленную в V7 связь: убирает её с `comments` и возвращает внешний ключ `reactions.article_id` с `ON DELETE CASCADE`. После применения V10 реакции удаляются вместе со статьёй.

## Кеширование

Общая опубликованная лента для ролей, кроме `EDITOR`/`ADMIN`, кешируется на 2 минуты, опубликованная статья по ID — на 5 минут. Списки комментариев, ответы и счётчики реакций кешируются на 2 минуты. Результат batch-запроса профилей хранится на 5 минут. Изменения статей, комментариев и реакций сбрасывают соответствующие кеши; загрузка обложки сбрасывает кеш статьи и ленты.

Кеши локальны для процесса. Изменение имени или аватара в user-service не сбрасывает кеш данных автора в article-service. Для маршрутов `/api/articles` и `/api/articles/*` также настроен ETag-фильтр. [Параметры и ограничения кеширования](../operations.md#кеширование).

## Ошибки

| HTTP | `code` | Причина |
| --- | --- | --- |
| 400 | `Validation error` | Тело запроса не прошло проверку полей |
| 400 | `VALIDATION_ERROR` | Параметры метода не прошли проверку, например `page < 0` или `size > 100` |
| 400 | `INVALID_JSON` | Некорректное тело JSON |
| 400 | `UNKNOWN_REACTION` | Передана строка с неизвестным типом реакции |
| 400 | `INVALID_FILE_REQUEST` | Неизвестная категория либо file-service отклонил файл |
| 401 | — | Токен отсутствует или не прошёл проверку |
| 403 | — | Роль отклонена на уровне Spring Security |
| 403 | `NOT_ENOUGH_RIGHTS` | Операция отклонена проверкой в article-service |
| 404 | `NOT_FOUND` | Статья, изображение, комментарий или удаляемая реакция текущего аккаунта не найдены |
| 409 | `INCORRECT_ARTICLE_STATUS` | Операция недоступна для текущего статуса статьи, в том числе создание комментария, установка реакции или отзыв вне `PENDING_REVIEW` |
| 409 | `ILLEGAL_COMMENT_STATE` | Редактируемый или удаляемый комментарий уже удалён либо относится к другой статье |
| 502 | `FILE_UPLOAD_FAILED` | File-service недоступен, вернул серверную ошибку или пустой ключ |

Обработанные сервисом ошибки содержат поля `code`, `message` и `errors`. Для ошибок полей `errors` содержит сообщения по каждому полю, в остальных случаях возвращается `{}` или `null`.


Попытка ответить на удалённый комментарий выбрасывает `IllegalStateException`, для которого отдельный обработчик не задан. Принадлежность родителя другой статье приводит к `403 NOT_ENOUGH_RIGHTS`.
