# Вебзастосунок підтримки діяльності роботи готелю

Система класу PMS (Property Management System) для малого та середнього готелю: онлайн-бронювання
та оплата для гостей, «Шахматка» і операції рецепції для адміністратора, мобільний список завдань
для покоївок. Реалізовано відповідно до технічного завдання КПІ.ІП-2ХХХ.045440.01.91.

| Частина | Технології |
|---|---|
| Серверна | Java 21, Spring Boot 4.1 (Web MVC, Security, Data JPA, Validation, Mail, Actuator), Flyway, Thymeleaf |
| База даних | PostgreSQL 17 (зовнішній сервер або вбудований екземпляр для автономного режиму) |
| Клієнтська | React 19 + TypeScript, Vite, React Router, TanStack Query, React Hook Form + Zod |
| Безпека | JWT (HMAC-SHA256) + HttpOnly refresh-cookie, BCrypt, TOTP 2FA, rate limiting, CSP |

## Швидкий старт для розробки (IntelliJ IDEA)

Потрібно: JDK 21+ і Node.js 20+. PostgreSQL встановлювати не обов'язково: профіль `dev`
запускає вбудований PostgreSQL (дані в `backend/data/postgres`).

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

```bash
cd frontend
npm install
npm run dev
```

Відкрийте http://localhost:5173. Vite проксіює `/api`, `/uploads` і `/gateway` на бекенд (порт 8080).

В IntelliJ IDEA відкрийте теку проєкту, імпортуйте `backend/pom.xml` як Maven-проєкт і запустіть
`HotelApplication` з активним профілем `dev` (Run Configuration → Active profiles: `dev`).

### Облікові записи демонстраційних даних

| Роль | Логін | Пароль |
|---|---|---|
| Адміністратор | admin@hotel.local | Admin#2026 |
| Покоївка | maid@hotel.local | Maid#2026 |
| Гість | guest@hotel.local | Guest#2026 |

Під час першого входу адміністратор налаштовує двофакторну автентифікацію: сканує QR-код у
Google Authenticator, Microsoft Authenticator або іншому TOTP-застосунку. Для локального
налагодження 2FA можна вимкнути змінною `ADMIN_MFA_REQUIRED=false`.

### Тестова онлайн-оплата

Оплата проходить через вбудований тестовий платіжний шлюз (окрема сторінка `/gateway/checkout/...`,
що імітує зовнішнього провайдера; результат повертається підписаним HMAC webhook-ом).

| Картка | Результат |
|---|---|
| 4242 4242 4242 4242 | успішна оплата |
| 4000 0000 0000 0002 | відмова банку |
| 4000 0000 0000 9995 | недостатньо коштів |

Термін дії — будь-яка майбутня дата, CVC — будь-які 3 цифри. Листи (ваучер, підтвердження,
відновлення пароля) у режимі розробки зберігаються як HTML-файли в `backend/data/mail-outbox`.

### Оплата через Stripe

Замість тестового шлюзу можна підключити [Stripe Checkout](https://docs.stripe.com/payments/checkout):
гість оплачує на сторінці `checkout.stripe.com`, результат приходить підписаним webhook-ом Stripe
і додатково звіряється запитом до API, коли гість повертається на сайт. Повернення коштів
з панелі адміністратора виконуються через Stripe Refunds на картку гостя.

1. Зареєструйтеся на [dashboard.stripe.com](https://dashboard.stripe.com) і увімкніть **Test mode**.
   У розділі Developers → API keys скопіюйте **Secret key** (`sk_test_…`).
2. Впишіть ключі у файл `.env` у корені проєкту (його читають і бекенд, і `docker compose`;
   файл виключено з git і Docker-образу):

   ```properties
   PAYMENT_GATEWAY=stripe
   STRIPE_SECRET_KEY=sk_test_...
   STRIPE_WEBHOOK_SECRET=whsec_...
   ```

   Або задайте ті самі змінні оточення — вони мають вищий пріоритет за `.env`:

   ```powershell
   $env:PAYMENT_GATEWAY = "stripe"
   $env:STRIPE_SECRET_KEY = "sk_test_..."
   $env:STRIPE_WEBHOOK_SECRET = "whsec_..."
   ```

3. Webhook:
   - **локально** — встановіть [Stripe CLI](https://docs.stripe.com/stripe-cli) і виконайте
     `stripe listen --forward-to localhost:8080/api/payments/stripe/webhook`;
     команда виведе `whsec_…` для `STRIPE_WEBHOOK_SECRET`;
   - **на сервері** — Developers → Webhooks → Add endpoint: `<APP_PUBLIC_URL>/api/payments/stripe/webhook`,
     події `checkout.session.completed`, `checkout.session.async_payment_succeeded`,
     `checkout.session.async_payment_failed`, `checkout.session.expired`; секрет підпису — у `STRIPE_WEBHOOK_SECRET`.
4. Перезапустіть бекенд. Тестові картки Stripe: `4242 4242 4242 4242` — успіх,
   `4000 0000 0000 0002` — відмова, `4000 0025 0000 3155` — з підтвердженням 3-D Secure.

Без webhook оплата теж підтвердиться — звіркою зі Stripe на сторінці результату та планувальником,
але webhook потрібен, щоб оплату було зараховано, навіть якщо гість закрив вкладку.
Ключ `sk_live_…` вмикає реальні списання; перед цим задайте `APP_PUBLIC_URL` з HTTPS-адресою сайту.

### Справжня пошта (SMTP)

За замовчуванням листи (підтвердження бронювання, ваучер, відновлення пароля) зберігаються як HTML-файли
у `backend/data/mail-outbox`. Щоб гості отримували їх на пошту, підключіть будь-який SMTP-сервіс
у файлі `.env` і перезапустіть бекенд.

**Gmail** (до ~500 листів на добу):

1. Увімкніть двоетапну перевірку в акаунті Google.
2. Створіть пароль застосунку: [myaccount.google.com/apppasswords](https://myaccount.google.com/apppasswords).
3. Заповніть `.env`:

   ```properties
   MAIL_MODE=smtp
   MAIL_HOST=smtp.gmail.com
   MAIL_PORT=587
   MAIL_SMTP_AUTH=true
   MAIL_STARTTLS=true
   MAIL_USERNAME=you@gmail.com
   MAIL_PASSWORD=abcdefghijklmnop
   MAIL_FROM_ADDRESS=you@gmail.com
   ```

**Brevo** (300 листів на добу безкоштовно, можна відправляти від імені підтвердженої адреси):
`MAIL_HOST=smtp-relay.brevo.com`, `MAIL_PORT=587`, логін і SMTP-ключ — у Brevo → SMTP & API.

Під час запуску бекенд перевіряє з'єднання й автентифікацію; результат видно в журналі та в адмінці
на сторінці «Стан системи», де є кнопка «Надіслати тестовий лист собі». Якщо SMTP недоступний,
лист не втрачається — він зберігається в outbox.

## Збірка та інсталяційна версія

| Команда | Результат |
|---|---|
| `build.ps1` / `build.sh` | `backend/target/hotel-management.jar` — один виконуваний архів, що містить і сервер, і зібраний фронтенд |
| `installer/package.ps1` | `dist/hotel-management-1.0.0.zip` (jar + `start.bat`/`start.sh` + `config/application.yml`) і `dist/HotelManagement-1.0.0-windows.zip` (з вбудованою Java, запуск `HotelManagement.exe`) |
| `docker compose up -d --build` | PostgreSQL 17 + застосунок (http://localhost:8080) + Mailpit для перегляду листів (http://localhost:8025) |

Автономний запуск jar з вбудованою базою даних:

```bash
java -jar backend/target/hotel-management.jar --spring.profiles.active=standalone
```

Із зовнішнім PostgreSQL (база `hotel` має існувати; схема створюється міграціями Flyway автоматично):

```bash
DB_URL=jdbc:postgresql://localhost:5432/hotel DB_USERNAME=hotel DB_PASSWORD=secret java -jar hotel-management.jar
```

Якщо після аварійного завершення процесу автономна версія не стартує через зайнятий порт бази даних,
завершіть залишкові процеси `postgres.exe` у диспетчері завдань.

### Основні змінні оточення

| Змінна | Призначення | За замовчуванням |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | підключення до PostgreSQL | `jdbc:postgresql://localhost:5432/hotel` |
| `EMBEDDED_DB` | вбудований PostgreSQL | `false` (`true` у профілях `dev`, `standalone`) |
| `APP_PUBLIC_URL` | адреса сайту для посилань у листах і редиректів платіжного шлюзу | `http://localhost:8080` |
| `JWT_SECRET` | секрет підпису JWT, щонайменше 32 символи | dev-значення, **змінити** |
| `PAYMENT_GATEWAY` | платіжний шлюз: `sandbox` (вбудований тестовий) або `stripe` | `sandbox` |
| `STRIPE_SECRET_KEY` | секретний ключ Stripe (`sk_test_…` / `sk_live_…`) | — |
| `STRIPE_WEBHOOK_SECRET` | секрет підпису webhook Stripe (`whsec_…`) | — |
| `PAYMENT_SESSION_TTL` | час на проходження оплати (для Stripe — щонайменше 30 хв) | `30m` |
| `PAYMENT_CALLBACK_SECRET` | секрет HMAC-підпису webhook тестового шлюзу | dev-значення, **змінити** |
| `ADMIN_MFA_REQUIRED` | обов'язкова 2FA для адміністраторів | `true` |
| `MAIL_MODE` | `smtp`, `file` або `log` | `file` |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP-сервер | — |
| `MAIL_SMTP_AUTH`, `MAIL_STARTTLS`, `MAIL_SSL` | автентифікація, STARTTLS (порт 587) або SSL (порт 465) | `false` |
| `MAIL_FROM_ADDRESS`, `MAIL_FROM_NAME` | адреса та ім'я відправника (для Gmail — адреса акаунта) | `no-reply@hotel.local`, «Готель «Калина»» |
| `HOUSEKEEPING_INSPECTION` | після прибирання номер іде на перевірку адміністратору, а не одразу в «Чистий» | `false` |
| `SEED_DEMO_DATA` | створити демонстраційні номери й бронювання при першому запуску | `true` |
| `COOKIE_SECURE` | позначати cookie як Secure (за HTTPS) | `false` |

## Відповідність технічному завданню

| Вимога ТЗ | Реалізація |
|---|---|
| Реєстрація: формат і унікальність email, пароль 8–24 символи з літерою, цифрою та спецсимволом | `AuthDtos.RegisterRequest`, `ValidationRules`, клієнт: `RegisterPage`, `PasswordChecklist` |
| Авторизація з обробкою помилок, переадресація за роллю | `AuthService.login`, `LoginPage`, `homeForRole` |
| Відновлення пароля через email | `AuthService.forgotPassword/resetPassword`, одноразовий токен (SHA-256 у БД), 30 хв |
| Профіль: контактні дані, вихід, завершення сесій на інших пристроях | `ProfileController`, `SessionService`, `ProfilePage` |
| Пошук за датами, фільтри за категорією, ціною, спальними місцями; найближчі вільні дати | `AvailabilityService` (NOT EXISTS + перетин інтервалів), `HomePage` |
| Бронювання з перевіркою перетину дат і автоматичним розрахунком вартості | `BookingService`, `PricingService` + exclusion constraint PostgreSQL |
| Переадресація на платіжний шлюз, підтвердження від зовнішньої системи, статус «Оплачено», ваучер | `PaymentService`, `StripePaymentGateway` / `SandboxPaymentGateway`, `StripeWebhookController`, `PaymentController` (webhook), `EmailNotificationListener` |
| Номерний фонд: створення, редагування (ціна, категорія, місткість), фото, видалення | `RoomService`, `AdminRoomController`, `RoomsPage` |
| «Шахматка», статуси (підтверджено, скасовано, заїхав, виїхав), поселення / виселення | `BookingService.chessboard/applyAction`, `Chessboard`, `BookingDrawer` |
| Облікові записи персоналу, надання / зміна / відкликання ролей, блокування | `UserService`, `AdminUserController`, `UsersPage` |
| Фінансовий контроль, часткове та повне повернення коштів | `FinanceService`, `PaymentService.refund`, `FinancePage` |
| Інтерфейс покоївки (мобільний): список завдань, статус «Чистий» | `HousekeepingService`, `TasksPage` |
| RBAC, rate limiting входу, 2FA для адміністраторів | `SecurityConfig`, `RateLimitFilter`, `TotpService` |
| ACID і захист від подвійного бронювання | транзакції + `SELECT … FOR UPDATE` + `EXCLUDE USING gist` |
| Моніторинг продуктивності, централізоване логування помилок | `RequestLoggingFilter`, `RequestMetrics`, `ErrorLog`, `logback-spring.xml`, `/actuator`, `SystemPage` |
| Інсталяційна версія | `installer/package.ps1`, `Dockerfile`, `docker-compose.yml` |

> У пояснювальній записці (розд. 3.2) згадано стек Node.js / Prisma / VS Code. Реалізацію виконано
> відповідно до затвердженого ТЗ (п. 4.5.3–4.5.5): Java 21 + Spring, PostgreSQL, React, IntelliJ IDEA.
> Відповідні абзаци записки варто оновити.

## Архітектура

Монолітна клієнт-серверна архітектура: Spring Boot надає REST API (JSON), а зібраний React SPA
роздається з того ж сервера. Код серверної частини поділено на модулі за предметними областями
(`auth`, `user`, `room`, `booking`, `payment`, `housekeeping`, `notification`, `monitoring`).
Кожен модуль має шари контролер → сервіс → репозиторій.

```
backend/src/main/java/hotel
├── auth            автентифікація, JWT, сесії, 2FA (TOTP), rate limiting, відновлення пароля
├── user            профіль, адміністрування користувачів і ролей
├── room            номери, категорії, фото, публічний пошук
├── booking         бронювання, розрахунок вартості, «Шахматка», дашборд, планувальник
├── payment         транзакції, повернення, фінанси; gateway/ — шлюзи Stripe і тестовий
├── housekeeping    завдання покоївок, статуси номерів, журнал змін
├── notification    HTML-листи (Thymeleaf), SMTP / файловий outbox
├── monitoring      логування запитів, метрики, журнал помилок, стан системи
├── config          безпека, CORS/CSP, вбудований PostgreSQL, налаштування
└── seed            початкові облікові записи та демонстраційні дані
frontend/src
├── api             HTTP-клієнт (автооновлення токена), типи DTO, ендпоінти
├── auth            контекст автентифікації, обмеження маршрутів за роллю
├── components      UI-компоненти, «Шахматка», картка бронювання
├── layouts         макети: сайт, панель адміністратора, мобільний інтерфейс покоївки
├── pages           public / guest / admin / housekeeping
└── styles          дизайн-токени та стилі
```

### Захист від овербукінгу

1. Під час створення або зміни бронювання рядок номера блокується (`SELECT … FOR UPDATE`),
   тож паралельні транзакції для одного номера виконуються послідовно.
2. Перетин інтервалів перевіряється запитом `check_in < :checkOut AND check_out > :checkIn`
   серед активних бронювань (день виїзду вільний для нового заїзду).
3. На рівні СУБД діє обмеження
   `EXCLUDE USING gist (room_id WITH =, daterange(check_in, check_out, '[)') WITH &&)`.
   Навіть помилка в коді застосунку не дозволить записати два активні бронювання з перетином дат.

Інтеграційний тест `concurrentBookingAttemptsNeverOverbookTheRoom` запускає 8 одночасних спроб
забронювати той самий номер: успішною завжди є рівно одна.

### База даних

| Таблиця | Призначення |
|---|---|
| `users` | облікові записи (роль, BCrypt-хеш пароля, блокування, лічильник невдалих входів, TOTP) |
| `user_sessions` | сесії на пристроях: SHA-256 хеш refresh-токена, термін дії, відкликання |
| `password_reset_tokens` | одноразові токени відновлення пароля (хеш) |
| `room_categories` | категорії номерів |
| `rooms` | номери: місткість, спальні місця, ціна, стан прибирання, `version` (оптимістичне блокування) |
| `room_photos` | фотографії номерів |
| `bookings` | бронювання: знімок даних гостя і ціни, суми оплат і повернень, статуси |
| `booking_events` | детальна історія подій бронювання |
| `payments` | транзакції: оплати й повернення, спосіб, статус, ідентифікатори шлюзу |
| `housekeeping_log` | журнал змін стану номерів |
| `gateway_sandbox_sessions` | стан тестового платіжного шлюзу (емуляція зовнішньої системи) |

Схема створюється міграцією `backend/src/main/resources/db/migration/V1__initial_schema.sql`.

### REST API (основні ендпоінти)

| Метод і шлях | Доступ | Опис |
|---|---|---|
| `POST /api/auth/register`, `/login`, `/login/mfa`, `/refresh`, `/logout` | усі | реєстрація, вхід (з 2FA), оновлення токена, вихід |
| `POST /api/auth/password/forgot`, `/password/reset` | усі | відновлення пароля |
| `GET /api/rooms/search`, `/api/rooms/{id}`, `/api/rooms/{id}/quote`, `/api/categories` | усі | пошук, деталі номера, розрахунок вартості |
| `GET/PUT /api/profile`, `POST /api/profile/password`, `/api/profile/sessions…` | автентифіковані | профіль і сесії |
| `POST /api/bookings`, `GET /api/bookings`, `POST /api/bookings/{id}/pay`, `/cancel` | гість | бронювання та оплата |
| `POST /api/payments/webhook` | тестовий платіжний шлюз (HMAC) | результат транзакції |
| `POST /api/payments/stripe/webhook` | Stripe (`Stripe-Signature`) | події `checkout.session.*` |
| `POST /api/admin/system/test-email` | адміністратор | тестовий лист на власну адресу |
| `GET /api/admin/dashboard`, `/api/admin/chessboard` | адміністратор | панель і «Шахматка» |
| `/api/admin/bookings…` (`actions`, `payments`, `refunds`) | адміністратор | бронювання, поселення / виселення, оплати, повернення |
| `/api/admin/rooms…`, `/api/admin/categories…` | адміністратор | номерний фонд |
| `/api/admin/users…` | адміністратор | персонал, ролі, блокування |
| `/api/admin/finance/…`, `/api/admin/system` | адміністратор | фінанси, моніторинг |
| `GET /api/housekeeping/tasks`, `POST /api/housekeeping/rooms/{id}/start`, `/complete` | покоївка, адміністратор | завдання з прибирання |

## Тести

```bash
cd backend
./mvnw test
```

Бекенд (32 тести):

- модульні тести: розрахунок вартості, фінансові статуси, правила валідації, форматування;
- `TotpServiceTest`: тестові вектори RFC 6238, захист від повторного використання коду;
- `RateLimiterTest`: обмеження частоти запитів до входу та реєстрації;
- `StripeGatewayTest`: перетворення сум, перевірка підпису webhook Stripe;
- `HotelIntegrationTest` (на справжньому PostgreSQL): реєстрація, RBAC, блокування після 5 невдалих
  входів, відкликання сесій, бронювання й онлайн-оплата через підписаний webhook, паралельні
  бронювання, заселення лише після оплати, виселення і прибирання, часткове й повне повернення коштів,
  одноразове посилання відновлення пароля, блокування гостя адміністратором, створення персоналу й зміна
  ролі, відхилення неправильного коду 2FA, керування номерами, фільтри пошуку.

Фронтенд (31 тест і статичний аналіз):

```bash
cd frontend
npm test        # Vitest: безпечне перенаправлення після входу, виділення на «Шахматці», правила валідації, форматування
npm run lint    # ESLint: TypeScript, правила хуків React, доступність (jsx-a11y)
```
