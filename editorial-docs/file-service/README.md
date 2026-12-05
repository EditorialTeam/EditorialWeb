# file-service API

File-service хранит изображения в MinIO. В сети Compose он доступен по `http://file-service:8080`, публичное скачивание через gateway — по `http://localhost:8080/api/files`. PostgreSQL и Kafka сервис не использует.

## Публичное скачивание

| Метод | Путь | Авторизация | Ответ |
| --- | --- | --- | --- |
| GET | `/api/files?key=<objectKey>` | JWT не требуется | `200`, бинарное содержимое |

```sh
curl -G "http://localhost:8080/api/files" --data-urlencode "key=articles/1/example.png" -o image.png
```

В PowerShell используйте `curl.exe`. Ответ передаётся потоком с MIME и длиной объекта из MinIO, а также `Content-Disposition: inline` и `Cache-Control: max-age=604800, public` (7 дней). Этот заголовок задан у публичного скачивания; внутренний GET его не добавляет. Новая загрузка получает новый ключ, поэтому при замене изображения клиент должен использовать актуальный object key.

Ключ — идентификатор объекта в MinIO. Передавайте его в query-параметре `key` с URL-кодированием. Публичное скачивание доступно без JWT; доступ к операциям со статьями и профилями определяют соответствующие сервисы.

## Внутренний API

Внутренние маршруты вызываются напрямую из user-service и article-service в сети Compose. Gateway маршрутизирует публичное скачивание через `/api/files`.

| Метод | Путь | Запрос | Успешный ответ |
| --- | --- | --- | --- |
| POST | `/api/internal/files` | Multipart: `file`, `fileCategory`, `entityId` | `201`, `{"objectKey":"..."}` |
| GET | `/api/internal/files?key=...` | Ключ объекта | `200`, бинарное содержимое |
| DELETE | `/api/internal/files?key=...` | Ключ объекта | `204`, без тела |

Допустимые категории:

| `fileCategory` | `entityId` у вызывающего сервиса | Формат ключа |
| --- | --- | --- |
| `AVATAR` | ID аккаунта | `avatars/<entityId>/<uuid>.<ext>` |
| `COVER` | ID статьи | `covers/<entityId>/<uuid>.<ext>` |
| `ARTICLE_IMAGE` | ID статьи | `articles/<entityId>/<uuid>.<ext>` |

Права на операции со статьями и профилями проверяются вызывающим сервисом. File-service использует `entityId` при формировании ключа; новая загрузка получает новый UUID.

## Проверка файлов

Пустой файл и файл больше `10 * 1024 * 1024` байт отклоняются. Apache Tika определяет MIME по содержимому; переданные имя и `Content-Type` не определяют расширение итогового объекта.

| MIME | Расширение |
| --- | --- |
| `image/jpeg` | `.jpg` |
| `image/png` | `.png` |
| `image/gif` | `.gif` |
| `image/webp` | `.webp` |

Остальные MIME отклоняются. [Настройка размера HTTP-загрузки](../operations.md#конфигурация-приложений).

## MinIO

Нужны `MINIO_URL`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`. Имя bucket задано в `application.properties`: `minio.bucket=editorial-media` (может быть переопределено через `MINIO_BUCKET`). В Compose реквизиты берутся из `MINIO_ROOT_USER` и `MINIO_ROOT_PASSWORD` файла `.env`.

Bucket нужно создать отдельно через консоль `http://127.0.0.1:9001`. S3 API `minio:9000` доступен только внутри сети Compose. Данные сохраняются в `minio_data`.

## Ответы API

| HTTP | `code` | Причина |
| --- | --- | --- |
| 400 | `FAULTY_FILE` | Пустой, слишком большой или неподдерживаемый файл; также ошибки операций MinIO |
| 404 | `FILE_NOT_FOUND` | При скачивании MinIO вернул `NoSuchKey` |

Формат ответа с кодом ошибки — `{"code":"...","message":"..."}`.

Правила замены и удаления файлов описаны в [article-service](../article-service/README.md#обложка-и-изображения-статьи) и [user-service](../user-service/README.md#аватар).
