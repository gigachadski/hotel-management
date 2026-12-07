package hotel;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import hotel.auth.AuthenticatedUser;
import hotel.auth.PasswordResetToken;
import hotel.auth.PasswordResetTokenRepository;
import hotel.auth.RateLimiter;
import hotel.common.Tokens;
import hotel.auth.TotpService;
import hotel.booking.BookingDtos.CreateBookingRequest;
import hotel.booking.BookingService;
import hotel.config.AppProperties;
import hotel.payment.gateway.GatewayCallback;
import hotel.payment.gateway.HmacSigner;
import hotel.payment.gateway.SandboxPaymentGateway;
import hotel.room.HousekeepingStatus;
import hotel.room.Room;
import hotel.room.RoomRepository;
import hotel.user.Role;
import hotel.user.User;
import hotel.user.UserRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Інтеграційні тести на справжній СУБД PostgreSQL (вбудований екземпляр):
 * реєстрація та вхід, рольовий доступ, 2FA, блокування після невдалих спроб, бронювання,
 * захист від овербукінгу при паралельних запитах, онлайн-оплата через webhook, поселення та виселення,
 * повернення коштів, відновлення пароля, блокування, керування персоналом і номерами, фільтри пошуку.
 */
@SpringBootTest
@ActiveProfiles("test")
class HotelIntegrationTest {

    @Autowired
    WebApplicationContext context;
    @Autowired
    UserRepository users;
    @Autowired
    RoomRepository rooms;
    @Autowired
    BookingService bookingService;
    @Autowired
    TotpService totp;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    AppProperties properties;
    @Autowired
    RateLimiter rateLimiter;
    @Autowired
    Clock clock;
    @Autowired
    PasswordResetTokenRepository resetTokens;
    @Autowired
    SandboxPaymentGateway sandboxGateway;

    MockMvc mvc;
    private static String adminToken;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        rateLimiter.reset();
    }

    // ---------- Допоміжні методи ----------

    private MvcResult postJson(String url, String json, String token) throws Exception {
        var request = post(url).contentType(MediaType.APPLICATION_JSON).content(json);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(request).andReturn();
    }

    private String register(String email) throws Exception {
        MvcResult result = postJson("/api/auth/register", """
                {"email":"%s","password":"Guest#2026","firstName":"Тест","lastName":"Гість",
                 "phone":"+380501112233","acceptTerms":true}
                """.formatted(email), null);
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = postJson("/api/auth/login",
                "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password), null);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    /** Вхід адміністратора з двофакторною автентифікацією (код обчислюється за секретом з БД). */
    private synchronized String admin() throws Exception {
        if (adminToken != null) {
            return adminToken;
        }
        MvcResult step1 = postJson("/api/auth/login",
                "{\"email\":\"admin@hotel.local\",\"password\":\"Admin#2026\"}", null);
        String body = step1.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.status")).isIn("MFA_SETUP_REQUIRED", "MFA_REQUIRED");
        assertThat((String) JsonPath.read(body, "$.accessToken")).isNull();
        String mfaToken = JsonPath.read(body, "$.mfaToken");
        String secret = users.findByEmail("admin@hotel.local").orElseThrow().getTotpSecret();
        MvcResult step2 = postJson("/api/auth/login/mfa",
                "{\"mfaToken\":\"%s\",\"code\":\"%s\"}".formatted(mfaToken, totp.currentCode(secret)), null);
        assertThat(step2.getResponse().getStatus()).isEqualTo(200);
        adminToken = JsonPath.read(step2.getResponse().getContentAsString(), "$.accessToken");
        return adminToken;
    }

    private Room room(String number) {
        return rooms.findAll().stream().filter(r -> r.getNumber().equals(number)).findFirst().orElseThrow();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    // ---------- Тести ----------

    @Test
    void registrationValidatesInputAndEmailUniqueness() throws Exception {
        MvcResult invalid = postJson("/api/auth/register", """
                {"email":"not-an-email","password":"short","firstName":"","lastName":"Гість",
                 "phone":"123","acceptTerms":false}
                """, null);
        assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
        String body = invalid.getResponse().getContentAsString();
        assertThat(body).contains("email", "password", "firstName", "phone", "acceptTerms");

        register("unique.guest@example.com");
        MvcResult duplicate = postJson("/api/auth/register", """
                {"email":"UNIQUE.GUEST@example.com","password":"Guest#2026","firstName":"Інший","lastName":"Гість",
                 "phone":"+380501112233","acceptTerms":true}
                """, null);
        assertThat(duplicate.getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void roleBasedAccessControl() throws Exception {
        mvc.perform(get("/api/admin/dashboard")).andExpect(status().isUnauthorized());
        String guest = register("rbac.guest@example.com");
        mvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + guest)).andExpect(status().isForbidden());
        mvc.perform(get("/api/housekeeping/tasks").header("Authorization", "Bearer " + guest)).andExpect(status().isForbidden());

        String maid = login("maid@hotel.local", "Maid#2026");
        mvc.perform(get("/api/housekeeping/tasks").header("Authorization", "Bearer " + maid)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/rooms").header("Authorization", "Bearer " + maid)).andExpect(status().isForbidden());

        mvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRooms").isNumber());
    }

    @Test
    void accountIsLockedAfterFiveFailedLogins() throws Exception {
        register("lockout@example.com");
        for (int i = 0; i < 4; i++) {
            assertThat(postJson("/api/auth/login", "{\"email\":\"lockout@example.com\",\"password\":\"Wrong#1234\"}", null)
                    .getResponse().getStatus()).isEqualTo(401);
        }
        assertThat(postJson("/api/auth/login", "{\"email\":\"lockout@example.com\",\"password\":\"Wrong#1234\"}", null)
                .getResponse().getStatus()).isEqualTo(423);
        // навіть правильний пароль не допускається, поки діє блокування
        assertThat(postJson("/api/auth/login", "{\"email\":\"lockout@example.com\",\"password\":\"Guest#2026\"}", null)
                .getResponse().getStatus()).isEqualTo(423);
    }

    @Test
    void revokingOtherSessionsInvalidatesTheirTokensImmediately() throws Exception {
        register("sessions@example.com");
        String phone = login("sessions@example.com", "Guest#2026");
        String laptop = login("sessions@example.com", "Guest#2026");
        mvc.perform(get("/api/profile").header("Authorization", "Bearer " + phone)).andExpect(status().isOk());

        mvc.perform(post("/api/profile/sessions/revoke-others").header("Authorization", "Bearer " + laptop))
                .andExpect(status().isOk());
        mvc.perform(get("/api/profile").header("Authorization", "Bearer " + phone)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/profile").header("Authorization", "Bearer " + laptop)).andExpect(status().isOk());
    }

    @Test
    void guestBooksRoomAndPaysOnlineThroughSignedWebhook() throws Exception {
        String token = register("payer@example.com");
        Room room = room("202");
        LocalDate in = today().plusDays(60);
        LocalDate out = in.plusDays(3);

        mvc.perform(get("/api/rooms/search").param("checkIn", in.toString()).param("checkOut", out.toString())
                        .param("guests", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rooms[?(@.room.number == '202')]").exists());

        MvcResult created = postJson("/api/bookings", """
                {"roomId":%d,"checkIn":"%s","checkOut":"%s","guests":2}
                """.formatted(room.getId(), in, out), token);
        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        String json = created.getResponse().getContentAsString();
        int bookingId = JsonPath.read(json, "$.id");
        assertThat((String) JsonPath.read(json, "$.status")).isEqualTo("PENDING");
        // 2300 × 3 + 40 × 2 × 3 = 7140
        assertThat(new BigDecimal(JsonPath.read(json, "$.totalAmount").toString())).isEqualByComparingTo("7140");

        // перетин дат з існуючим бронюванням блокується
        MvcResult overlap = postJson("/api/bookings", """
                {"roomId":%d,"checkIn":"%s","checkOut":"%s","guests":1}
                """.formatted(room.getId(), in.plusDays(1), out.plusDays(1)), register("other@example.com"));
        assertThat(overlap.getResponse().getStatus()).isEqualTo(409);

        MvcResult pay = postJson("/api/bookings/" + bookingId + "/pay", "{}", token);
        assertThat(pay.getResponse().getStatus()).isEqualTo(200);
        String paymentId = JsonPath.read(pay.getResponse().getContentAsString(), "$.paymentId");
        String redirect = JsonPath.read(pay.getResponse().getContentAsString(), "$.redirectUrl");
        String sessionId = redirect.substring(redirect.lastIndexOf('/') + 1);

        GatewayCallback callback = new GatewayCallback(sessionId, paymentId, "SUCCEEDED", "tx_test_1",
                new BigDecimal("7140.00"), "UAH", "4242", null);
        String callbackJson = """
                {"sessionId":"%s","merchantReference":"%s","status":"SUCCEEDED","transactionId":"tx_test_1",
                 "amount":7140.00,"currency":"UAH","cardLast4":"4242"}
                """.formatted(sessionId, paymentId);

        // підроблене сповіщення без коректного підпису відхиляється
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(callbackJson)
                        .header("X-Gateway-Signature", "deadbeef"))
                .andExpect(status().isUnauthorized());

        String signature = HmacSigner.sign(properties.payment().callbackSecret(), callback.canonical());
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(callbackJson)
                        .header("X-Gateway-Signature", signature))
                .andExpect(status().isOk());
        // повторне сповіщення ідемпотентне
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON).content(callbackJson)
                        .header("X-Gateway-Signature", signature))
                .andExpect(status().isOk());

        mvc.perform(get("/api/bookings/" + bookingId).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.booking.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.booking.balanceDue").value(0));
    }

    @Test
    void concurrentBookingAttemptsNeverOverbookTheRoom() throws Exception {
        Room room = room("205");
        LocalDate in = today().plusDays(120);
        LocalDate out = in.plusDays(2);
        List<User> guests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            User u = new User();
            u.setEmail("race" + i + "-" + UUID.randomUUID() + "@example.com");
            u.setPasswordHash(passwordEncoder.encode("Guest#2026"));
            u.setFirstName("Гість");
            u.setLastName("Номер" + i);
            u.setPhone("+380500000000");
            u.setRole(Role.GUEST);
            guests.add(users.save(u));
        }

        ExecutorService pool = Executors.newFixedThreadPool(guests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (User g : guests) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    bookingService.createOnline(new AuthenticatedUser(g.getId(), g.getEmail(), g.getFullName(), Role.GUEST, UUID.randomUUID()),
                            new CreateBookingRequest(room.getId(), in, out, 1, null));
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int successes = 0;
        for (Future<Boolean> f : results) {
            if (f.get(60, TimeUnit.SECONDS)) {
                successes++;
            }
        }
        pool.shutdown();
        assertThat(successes).as("лише одне бронювання має бути успішним").isEqualTo(1);
    }

    @Test
    void checkInRequiresFullPaymentAndCheckOutMarksRoomDirty() throws Exception {
        String admin = admin();
        Room room = room("104");
        LocalDate in = today();
        MvcResult created = postJson("/api/admin/bookings", """
                {"roomId":%d,"checkIn":"%s","checkOut":"%s","guests":1,"confirmed":true,
                 "guest":{"firstName":"Петро","lastName":"Іваненко","email":"petro@example.com","phone":"+380671234567"}}
                """.formatted(room.getId(), in, in.plusDays(1)), admin);
        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        int id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        String total = JsonPath.read(created.getResponse().getContentAsString(), "$.totalAmount").toString();

        MvcResult unpaid = postJson("/api/admin/bookings/" + id + "/actions", "{\"action\":\"CHECK_IN\"}", admin);
        assertThat(unpaid.getResponse().getStatus()).isEqualTo(422);
        assertThat(unpaid.getResponse().getContentAsString()).contains("PAYMENT_REQUIRED");

        assertThat(postJson("/api/admin/bookings/" + id + "/payments",
                "{\"amount\":%s,\"method\":\"CASH\"}".formatted(total), admin).getResponse().getStatus()).isEqualTo(200);

        MvcResult checkIn = postJson("/api/admin/bookings/" + id + "/actions", "{\"action\":\"CHECK_IN\"}", admin);
        assertThat(checkIn.getResponse().getStatus()).isEqualTo(200);
        assertThat((String) JsonPath.read(checkIn.getResponse().getContentAsString(), "$.status")).isEqualTo("CHECKED_IN");

        MvcResult checkOut = postJson("/api/admin/bookings/" + id + "/actions", "{\"action\":\"CHECK_OUT\"}", admin);
        assertThat(checkOut.getResponse().getStatus()).isEqualTo(200);
        assertThat(rooms.findById(room.getId()).orElseThrow().getHousekeepingStatus()).isEqualTo(HousekeepingStatus.DIRTY);

        // покоївка прибирає номер — він знову чистий
        String maid = login("maid@hotel.local", "Maid#2026");
        mvc.perform(post("/api/housekeeping/rooms/" + room.getId() + "/complete").header("Authorization", "Bearer " + maid))
                .andExpect(status().isOk());
        assertThat(rooms.findById(room.getId()).orElseThrow().getHousekeepingStatus()).isEqualTo(HousekeepingStatus.CLEAN);
    }

    /**
     * Онлайн-бронювання гостя, оплачене через сторінку тестового шлюзу (як у браузері) та підписане сповіщення
     * з номером транзакції, виданим шлюзом, — за ним потім можливе повернення коштів. Повертає id бронювання.
     */
    private int bookAndPay(String token, String roomNumber, LocalDate in, int nights) throws Exception {
        MvcResult created = postJson("/api/bookings", """
                {"roomId":%d,"checkIn":"%s","checkOut":"%s","guests":1}
                """.formatted(room(roomNumber).getId(), in, in.plusDays(nights)), token);
        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        int bookingId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        BigDecimal total = new BigDecimal(JsonPath.read(created.getResponse().getContentAsString(), "$.totalAmount").toString())
                .setScale(2);

        MvcResult pay = postJson("/api/bookings/" + bookingId + "/pay", "{}", token);
        String paymentId = JsonPath.read(pay.getResponse().getContentAsString(), "$.paymentId");
        String redirect = JsonPath.read(pay.getResponse().getContentAsString(), "$.redirectUrl");
        String sessionId = redirect.substring(redirect.lastIndexOf('/') + 1);
        mvc.perform(post("/gateway/checkout/" + sessionId + "/pay")
                        .param("cardNumber", "4242 4242 4242 4242").param("expiry", "12/30")
                        .param("cvc", "123").param("holder", "TEST GUEST"))
                .andExpect(status().is3xxRedirection());
        // у тестах адреса webhook недосяжна, тож сповіщення шлюзу доставляємо вручну
        String transactionId = sandboxGateway.find(sessionId).orElseThrow().transactionId();
        assertThat(transactionId).isNotNull();
        GatewayCallback callback = new GatewayCallback(sessionId, paymentId, "SUCCEEDED", transactionId, total, "UAH", "4242", null);
        mvc.perform(post("/api/payments/webhook").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":"%s","merchantReference":"%s","status":"SUCCEEDED","transactionId":"%s",
                                 "amount":%s,"currency":"UAH","cardLast4":"4242"}
                                """.formatted(sessionId, paymentId, transactionId, total.toPlainString()))
                        .header("X-Gateway-Signature", HmacSigner.sign(properties.payment().callbackSecret(), callback.canonical())))
                .andExpect(status().isOk());
        return bookingId;
    }

    @Test
    void guestCancellationIsRefundedPartiallyThenInFull() throws Exception {
        String guest = register("refund.guest@example.com");
        int id = bookAndPay(guest, "102", today().plusDays(90), 2);

        mvc.perform(post("/api/bookings/" + id + "/cancel").header("Authorization", "Bearer " + guest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.refundRequested").value(true));

        String admin = admin();
        BigDecimal paid = new BigDecimal(JsonPath.read(mvc.perform(get("/api/admin/bookings/" + id)
                .header("Authorization", "Bearer " + admin)).andReturn().getResponse().getContentAsString(), "$.booking.paidAmount").toString());

        // повернення не може перевищувати сплачене
        MvcResult tooMuch = postJson("/api/admin/bookings/" + id + "/refunds",
                "{\"amount\":%s,\"method\":\"ORIGINAL\"}".formatted(paid.add(BigDecimal.ONE)), admin);
        assertThat(tooMuch.getResponse().getStatus()).isEqualTo(422);
        assertThat(tooMuch.getResponse().getContentAsString()).contains("REFUND_TOO_LARGE");

        MvcResult partial = postJson("/api/admin/bookings/" + id + "/refunds",
                "{\"amount\":1000,\"method\":\"ORIGINAL\",\"reason\":\"Штраф за пізнє скасування\"}", admin);
        assertThat(partial.getResponse().getStatus()).isEqualTo(200);
        assertThat((String) JsonPath.read(partial.getResponse().getContentAsString(), "$.paymentStatus")).isEqualTo("PARTIALLY_REFUNDED");

        MvcResult rest = postJson("/api/admin/bookings/" + id + "/refunds",
                "{\"amount\":%s,\"method\":\"ORIGINAL\"}".formatted(paid.subtract(new BigDecimal("1000"))), admin);
        assertThat(rest.getResponse().getStatus()).isEqualTo(200);
        assertThat((String) JsonPath.read(rest.getResponse().getContentAsString(), "$.paymentStatus")).isEqualTo("REFUNDED");
        assertThat((Boolean) JsonPath.read(rest.getResponse().getContentAsString(), "$.refundRequested")).isFalse();

        // гість не має доступу до фінансових операцій
        assertThat(postJson("/api/admin/bookings/" + id + "/refunds", "{\"amount\":1,\"method\":\"CASH\"}", guest)
                .getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void passwordResetLinkIsSingleUseAndEndsAllSessions() throws Exception {
        // відповідь однакова для неіснуючої пошти — не можна дізнатися, хто зареєстрований
        assertThat(postJson("/api/auth/password/forgot", "{\"email\":\"nobody@example.com\"}", null)
                .getResponse().getStatus()).isEqualTo(200);

        String oldSession = register("reset@example.com");
        User user = users.findByEmail("reset@example.com").orElseThrow();
        String token = "reset-token-" + UUID.randomUUID();
        resetTokens.save(new PasswordResetToken(user, Tokens.sha256(token), clock.instant(), clock.instant().plusSeconds(1800)));

        MvcResult weak = postJson("/api/auth/password/reset",
                "{\"token\":\"%s\",\"newPassword\":\"weak\"}".formatted(token), null);
        assertThat(weak.getResponse().getStatus()).isEqualTo(400);

        assertThat(postJson("/api/auth/password/reset", "{\"token\":\"%s\",\"newPassword\":\"Fresh#2027\"}".formatted(token), null)
                .getResponse().getStatus()).isEqualTo(200);
        // посилання одноразове
        MvcResult reused = postJson("/api/auth/password/reset",
                "{\"token\":\"%s\",\"newPassword\":\"Other#2027\"}".formatted(token), null);
        assertThat(reused.getResponse().getStatus()).isEqualTo(400);
        assertThat(reused.getResponse().getContentAsString()).contains("RESET_TOKEN_INVALID");

        mvc.perform(get("/api/profile").header("Authorization", "Bearer " + oldSession)).andExpect(status().isUnauthorized());
        assertThat(postJson("/api/auth/login", "{\"email\":\"reset@example.com\",\"password\":\"Guest#2026\"}", null)
                .getResponse().getStatus()).isEqualTo(401);
        login("reset@example.com", "Fresh#2027");
    }

    @Test
    void blockedGuestLosesAccessImmediately() throws Exception {
        String guest = register("blocked@example.com");
        long id = users.findByEmail("blocked@example.com").orElseThrow().getId();
        String admin = admin();

        assertThat(postJson("/api/admin/users/" + id + "/block", "{\"reason\":\"Порушення правил\"}", admin)
                .getResponse().getStatus()).isEqualTo(200);
        mvc.perform(get("/api/profile").header("Authorization", "Bearer " + guest)).andExpect(status().isUnauthorized());
        MvcResult denied = postJson("/api/auth/login", "{\"email\":\"blocked@example.com\",\"password\":\"Guest#2026\"}", null);
        assertThat(denied.getResponse().getStatus()).isEqualTo(403);
        assertThat(denied.getResponse().getContentAsString()).contains("ACCOUNT_BLOCKED");

        assertThat(postJson("/api/admin/users/" + id + "/unblock", "{}", admin).getResponse().getStatus()).isEqualTo(200);
        login("blocked@example.com", "Guest#2026");
    }

    @Test
    void adminCreatesStaffAndRoleChangeEndsTheirSessions() throws Exception {
        String admin = admin();
        MvcResult created = postJson("/api/admin/users", """
                {"email":"new.maid@hotel.local","password":"Maid#2027","firstName":"Ірина","lastName":"Коваль",
                 "phone":"+380671112233","role":"HOUSEKEEPER"}
                """, admin);
        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        int id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        String maid = login("new.maid@hotel.local", "Maid#2027");
        mvc.perform(get("/api/housekeeping/tasks").header("Authorization", "Bearer " + maid)).andExpect(status().isOk());

        mvc.perform(patch("/api/admin/users/" + id + "/role")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"GUEST\"}")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("GUEST"));
        // стара сесія з правами покоївки більше не діє
        mvc.perform(get("/api/housekeeping/tasks").header("Authorization", "Bearer " + maid)).andExpect(status().isUnauthorized());
        String asGuest = login("new.maid@hotel.local", "Maid#2027");
        mvc.perform(get("/api/housekeeping/tasks").header("Authorization", "Bearer " + asGuest)).andExpect(status().isForbidden());
    }

    @Test
    void adminLoginRequiresValidSecondFactor() throws Exception {
        admin(); // гарантує, що 2FA адміністратора вже налаштовано
        MvcResult step1 = postJson("/api/auth/login", "{\"email\":\"admin@hotel.local\",\"password\":\"Admin#2026\"}", null);
        assertThat((String) JsonPath.read(step1.getResponse().getContentAsString(), "$.status")).isEqualTo("MFA_REQUIRED");
        assertThat((String) JsonPath.read(step1.getResponse().getContentAsString(), "$.accessToken")).isNull();
        String mfaToken = JsonPath.read(step1.getResponse().getContentAsString(), "$.mfaToken");

        String secret = users.findByEmail("admin@hotel.local").orElseThrow().getTotpSecret();
        String wrong = totp.currentCode(secret).equals("000000") ? "111111" : "000000";
        MvcResult rejected = postJson("/api/auth/login/mfa", "{\"mfaToken\":\"%s\",\"code\":\"%s\"}".formatted(mfaToken, wrong), null);
        assertThat(rejected.getResponse().getStatus()).isEqualTo(401);
        assertThat(rejected.getResponse().getContentAsString()).doesNotContain("accessToken\":\"");

        // токен першого кроку не дає доступу до API
        mvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + mfaToken)).andExpect(status().isUnauthorized());
    }

    @Test
    void adminRoomManagementValidatesInputAndUniqueness() throws Exception {
        String admin = admin();
        long categoryId = room("101").getCategory().getId();

        MvcResult invalid = postJson("/api/admin/rooms", """
                {"number":"","name":"","categoryId":%d,"floor":1,"capacity":0,"beds":1,"pricePerNight":-5}
                """.formatted(categoryId), admin);
        assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
        assertThat(invalid.getResponse().getContentAsString()).contains("number", "name", "capacity", "pricePerNight");

        String roomJson = """
                {"number":"%s","name":"Тестовий номер","categoryId":%d,"floor":3,"capacity":2,"beds":1,
                 "pricePerNight":1999.00,"areaSqm":20}
                """;
        assertThat(postJson("/api/admin/rooms", roomJson.formatted("101", categoryId), admin).getResponse().getStatus()).isEqualTo(409);

        MvcResult created = postJson("/api/admin/rooms", roomJson.formatted("T-901", categoryId), admin);
        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        int id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        mvc.perform(get("/api/rooms/" + id)).andExpect(status().isOk()).andExpect(jsonPath("$.number").value("T-901"));

        mvc.perform(delete("/api/admin/rooms/" + id)
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        assertThat(rooms.findById((long) id)).isEmpty();
    }

    @Test
    void searchFiltersByCategoryPriceAndBeds() throws Exception {
        LocalDate in = today().plusDays(200);
        long categoryId = room("101").getCategory().getId();
        String body = mvc.perform(get("/api/rooms/search").param("checkIn", in.toString()).param("checkOut", in.plusDays(2).toString())
                        .param("categoryIds", String.valueOf(categoryId)).param("maxPrice", "2000").param("minBeds", "1"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> categories = JsonPath.read(body, "$.rooms[*].room.categoryId");
        List<Number> prices = JsonPath.read(body, "$.rooms[*].room.pricePerNight");
        assertThat(categories).isNotEmpty().allSatisfy(c -> assertThat(c.longValue()).isEqualTo(categoryId));
        assertThat(prices).allSatisfy(p -> assertThat(new BigDecimal(p.toString())).isLessThanOrEqualTo(new BigDecimal("2000")));

        String beds = mvc.perform(get("/api/rooms/search").param("minBeds", "2"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Integer> bedCounts = JsonPath.read(beds, "$.rooms[*].room.beds");
        assertThat(bedCounts).allSatisfy(b -> assertThat(b).isGreaterThanOrEqualTo(2));

        // виїзд раніше заїзду — помилка введення
        mvc.perform(get("/api/rooms/search").param("checkIn", in.toString()).param("checkOut", in.minusDays(1).toString()))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void adminCanSendTestEmailAndGuestCannot() throws Exception {
        String guest = register("mail.guest@example.com");
        mvc.perform(post("/api/admin/system/test-email").header("Authorization", "Bearer " + guest))
                .andExpect(status().isForbidden());
        // у тестах пошта в режимі log — лист не надсилається, але адміністратор отримує пояснення
        mvc.perform(post("/api/admin/system/test-email").header("Authorization", "Bearer " + admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("MAIL_MODE=smtp")));
        mvc.perform(get("/api/admin/system").header("Authorization", "Bearer " + admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mailMode").value("log"));
    }
}
