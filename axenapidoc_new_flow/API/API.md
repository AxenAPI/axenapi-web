# API

> Раздел описывает HTTP/REST интерфейсы сервиса. Включает примеры запросов, схемы и ответы.

- [Аутентификация](#аутентификация)
- [Заказы](#заказы)
- [Справочники](#справочники)

## Аутентификация

- Метод: `POST /v1/auth/token`
- Тело запроса:

```json
{
  "grant_type": "client_credentials",
  "client_id": "...",
  "client_secret": "..."
}
```

Ответ:

```json
{ "access_token": "<token>", "expires_in": 3600 }
```

> [!TIP]
> Используйте заголовок: `Authorization: Bearer <token>`

## Заказы

<details>
  <summary>Операции с заказами</summary>

  - Получение списка: `GET /v1/orders?limit=50`
  - Создание: `POST /v1/orders`
  - Получение по ID: `GET /v1/orders/{id}`
  - Обновление: `PATCH /v1/orders/{id}`

</details>

Пример запроса:

```http
GET /v1/orders?limit=2 HTTP/1.1
Host: api.example.com
Authorization: Bearer <token>
```

Пример ответа:

```json
{
  "items": [
    {"id":"o-1","status":"created"},
    {"id":"o-2","status":"done"}
  ]
}
```

Таблица полей заказа:

| Поле   | Тип     | Описание                 |
|--------|---------|--------------------------|
| id     | string  | Идентификатор            |
| status | string  | created | processing | done |
| total  | number  | Итоговая сумма           |

Диаграмма потока:

```mermaid
flowchart LR
  C[Клиент] -->|HTTP| G((API))
  G --> O[Создать заказ]
  G --> L[Список заказов]
```

## Справочники

- `GET /v1/dicts/countries`
- `GET /v1/dicts/currencies`

```yaml
countries:
  - RU
  - US
  - DE
```
