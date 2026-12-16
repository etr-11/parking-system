# Система управления парковкой

Учебный MVP для РТУ МИРЭА. Java 17, Spring Boot, Spring Cloud Gateway, PostgreSQL, Redis и Docker Compose.

## Запуск

Из корня проекта выполните `docker compose up --build`. Для уже собранных образов достаточно `docker compose up`. Приложения запускаются на 8080, 8082 и 8083. С хоста доступен только шлюз на 8080. [Swagger UI](http://localhost:8080/docs) показывает оба REST API и принимает токен через **Authorize**.

Демонстрационные настройки встроены в Compose. Настройки можно переопределить, скопировав `.env.example` в `.env`. Администратор при первом запуске — `admin@example.test` / `Admin-demo-123`. Обычного пользователя создаёт запрос регистрации. Для отдельного развёртывания задайте свои пароли, внутренний токен и случайный JWT-секрет длиной от 32 байт. PostgreSQL выполняет скрипт создания баз при первой инициализации тома.

## Демонстрация

Команды ниже рассчитаны на Bash. Нужны curl, jq и GNU date. Все запросы проходят через шлюз.

```bash
set -euo pipefail
api=http://localhost:8080
json='Content-Type: application/json'
admin=$(curl -fsS -H "$json" -d '{"email":"admin@example.test","password":"Admin-demo-123"}'   "$api/api/auth/login" | jq -er .accessToken)
parking=$(curl -fsS -H "Authorization: Bearer $admin" -H "$json"   -d '{"name":"Кампус","address":"Москва, проспект Вернадского","tariff":120}'   "$api/api/parkings" | jq -er .id)
space=$(curl -fsS -H "Authorization: Bearer $admin" -H "$json"   -d '{"label":"A-01","zone":"A","type":"STANDARD","enabled":true}'   "$api/api/parkings/$parking/spaces" | jq -er .id)
credentials=$(jq -nc --arg email "student-$(date +%s)@example.test"   '{email:$email,password:"Student-demo-123"}')
curl -fsS -H "$json" -d "$credentials" "$api/api/auth/register"
user=$(curl -fsS -H "$json" -d "$credentials" "$api/api/auth/login" | jq -er .accessToken)
auth="Authorization: Bearer $user"
from=$(date -u +%FT%TZ)
to=$(date -u -d '+90 minutes' +%FT%TZ)
curl -fsSG -H "$auth" --data-urlencode "from=$from" --data-urlencode "to=$to"   "$api/api/parkings/$parking/availability"
request=$(jq -nc --arg spaceId "$space" --arg from "$from" --arg to "$to"   '{spaceId:$spaceId,from:$from,to:$to}')
booking=$(curl -fsS -H "$auth" -H "$json" -d "$request" "$api/api/bookings" | jq -er .id)
curl -isS -H "$auth" -H "$json" -d "$request" "$api/api/bookings"  # HTTP 409
curl -fsS -H "$auth" -X POST "$api/api/bookings/$booking/cancel"
booking=$(curl -fsS -H "$auth" -H "$json" -d "$request" "$api/api/bookings" | jq -er .id)
curl -fsS -H "$auth" -X POST "$api/api/bookings/$booking/check-in"
curl -fsS -H "$auth" -X POST "$api/api/bookings/$booking/check-out"
curl -fsS -H "$auth" "$api/api/bookings"
docker compose logs booking-service
```

Первая бронь на 90 минут стоит предварительно 240 ₽. После отмены тот же интервал снова доступен. Вторая бронь при быстром выезде стоит 120 ₽. В журнале отображаются события создания и отмены с идентификатором запроса. Для демонстрации недоступности каталога остановите `parking-service` и повторите запрос доступности с уже выданным JWT. Ожидается HTTP 503. Восстановление — `docker compose start parking-service`.

## Архитектурные решения

| Паттерн | Где в коде | Какую проблему решает |
|---|---|---|
| API Gateway | `api-gateway`, класс `Gateway` | Даёт клиенту единый адрес и проверяет JWT до маршрутизации |
| Database per service | `docker-compose.yml`, `infra/postgres/init.sh`, миграции сервисов | Каждый сервис управляет своей схемой и данными |
| Controller → Service → Repository | `catalog/Catalog.java`, `identity/Identity.java`, `booking-service/api` и `persistence` | HTTP-контракты и DTO отделены от бизнес-логики и JPA |
| Мини-CQRS | `booking-service/command/BookingCommands.java`, `query/BookingQueries.java` | Команды меняют состояние, запросы строят выдачу |
| Redis-блокировка и ограничение БД | `integration/SpaceLock.java`, `V1__booking.sql` | Redis отсеивает одновременные команды, PostgreSQL защищает данные при истечении TTL |
| Доменные события | `domain/BookingEvents.java`, `integration/SpringBookingEvents.java` | Обработчик имитации уведомлений реагирует после успешного коммита |

Каталог и управление аккаунтами собраны в одном приложении, чтобы упростить запуск. `booking-service` получает каталог по HTTP с ограниченным временем ожидания. Между базами нет внешних ключей. Бронь хранит UUID места и снимок тарифа. Для надёжной внешней доставки событий следующим этапом могут стать RabbitMQ и transactional outbox.

## Модель данных

```mermaid
erDiagram
    PARKINGS ||--o{ SPACES : contains
    PARKINGS {
        uuid id PK
        string name
        string address
        decimal tariff
    }
    SPACES {
        uuid id PK
        uuid parking_id FK
        string label
        string zone
        string type
        boolean enabled
    }
    ACCOUNTS {
        uuid id PK
        string email UK
        string password_hash
        string role
    }
```

```mermaid
erDiagram
    BOOKINGS {
        uuid id PK
        uuid owner_id
        uuid space_id
        timestamp starts_at
        timestamp ends_at
        string status
        decimal tariff
        decimal estimated_cost
        decimal final_cost
        timestamp checked_in_at
        timestamp checked_out_at
    }
```

Переходы брони — `RESERVED → CHECKED_IN → COMPLETED` или `RESERVED → CANCELLED`. Заезд возможен внутри `[from, to)`. Запись без заезда остаётся в `RESERVED` и занимает свой интервал. Если предыдущая машина осталась после окончания интервала, ограничение БД блокирует следующий заезд до выезда. Тариф начисляется за каждый начатый час.

## Тесты

При установленных JDK 17+, Maven и Docker из корня проекта выполните `mvn test`. Юнит-тест округления можно запустить отдельно командой `mvn -pl booking-service -Dtest=BookingCostTest test`. Интеграционный тест вызывает две команды бронирования одновременно с реальными PostgreSQL и Redis. Он проверяет один успех и один HTTP-совместимый конфликт, отдельно проверяет ограничение PostgreSQL при записи в обход Redis и подтверждает допустимость соседнего интервала.

