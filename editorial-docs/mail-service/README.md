# mail-service API

Сервис отправляет письма с кодами подтверждения регистрации и восстановления пароля через SMTP. В сети Compose доступен по `http://mail-service:8080`. HTTP-порт на хост не опубликован, маршрута gateway к сервису нет. Внешний клиент использует методы [подтверждения почты](../auth-service/README.md#подтверждение-почты) и [восстановления пароля](../auth-service/README.md#восстановление-пароля) auth-service.

## Внутренняя отправка письма

| Метод | Путь | Тело запроса | Успешный ответ |
| --- | --- | --- | --- |
| POST | `/api/internal/mail/verification` | `email`, `emailCode` | `204`, без тела |

```json
{
  "email": "ivan@example.com",
  "emailCode": "012345"
}
```

Оба поля — непустые строки, проверяемые через `@Valid` и `@NotBlank`. Внутренний маршрут вызывается auth-service в сети Compose.

Отправка синхронная, через `JavaMailSender` и `SimpleMailMessage`. Адрес получателя берётся из `email`, отправитель — из `MAIL_SENDER`. Тема письма — «Подтверждение регистрации - Editorial», текст — «Ваш код - » и переданный код. Код генерирует и проверяет auth-service; mail-service не хранит аккаунты, коды и сроки их действия.

После завершения SMTP-вызова сервис возвращает `204`. Auth-service преобразует ошибку HTTP-вызова в `500 CODE_NOT_SENT`. События отправки и SMTP-ошибки записываются в журнал.

## SMTP и локальная почта

По умолчанию Compose направляет письма в `mailpit:1025` без авторизации и TLS. Mailpit перехватывает сообщения для локальной проверки; реальные адресаты их не получают. Откройте [локальный Mailpit](http://127.0.0.1:8025), найдите письмо по получателю и используйте код в `/api/auth/verify` для регистрации или `/api/auth/verify-password` для восстановления пароля. Тема письма в обоих сценариях остаётся «Подтверждение регистрации - Editorial».

При запуске Java напрямую SMTP-хост по умолчанию — `localhost`, порт — `1025`. Для реальной отправки через Яндекс в `.env.example` есть настройки порта `465`, SMTP AUTH и SSL. Используется пароль приложения, а не основной пароль ящика.

| Переменная | Назначение | По умолчанию при прямом запуске |
| --- | --- | --- |
| `SPRING_MAIL_HOST` | SMTP-хост | `localhost` (`mailpit` в Compose) |
| `SPRING_MAIL_PORT` | SMTP-порт | `1025` |
| `SPRING_MAIL_USERNAME` | Логин SMTP | Пустая строка |
| `SPRING_MAIL_PASSWORD` | Пароль SMTP | Пустая строка |
| `SPRING_MAIL_SMTP_AUTH` | SMTP-авторизация | `false` |
| `SPRING_MAIL_SMTP_SSL_ENABLE` | Неявный SSL и проверка имени SMTP-сервера | `false` |
| `SPRING_MAIL_SMTP_STARTTLS_ENABLE` | STARTTLS | `false` |
| `SPRING_MAIL_SMTP_STARTTLS_REQUIRED` | Обязательный STARTTLS | `false` |
| `MAIL_SENDER` | Заголовок `From` | `noreply@editorial.site` |
| `SPRING_MAIL_CONNECTION_TIMEOUT` | Таймаут соединения, мс | `10000` |
| `SPRING_MAIL_TIMEOUT` | Таймаут чтения, мс | `10000` |
| `SPRING_MAIL_WRITE_TIMEOUT` | Таймаут записи, мс | `10000` |

В Compose `MAIL_SENDER` по умолчанию берётся из `SPRING_MAIL_USERNAME`, а при его отсутствии — `noreply@editorial.test`. Для переопределения таймаутов передайте соответствующие переменные в окружение контейнера.

Данные SMTP и запуск контейнеров описаны в [инструкции эксплуатации](../operations.md). Для диагностики смотрите `docker compose logs --tail 100 mail-service auth-service`. В mail-service есть тесты формирования письма, проброса SMTP-ошибки и привязки настроек; реальные письма в этих проверках не отправляются.
