package hotel.payment.gateway;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import hotel.common.Formats;
import hotel.payment.gateway.SandboxPaymentGateway.SandboxSession;

import java.time.YearMonth;
import java.util.Optional;

/**
 * Хостингова сторінка оплати тестового платіжного шлюзу (імітує сторінку зовнішнього провайдера,
 * на яку перенаправляється гість). Дані картки обробляються лише тут і не потрапляють у систему готелю.
 */
@ConditionalOnProperty(prefix = "app.payment", name = "gateway", havingValue = "sandbox", matchIfMissing = true)
@Controller
@RequestMapping("/gateway/checkout")
public class SandboxGatewayController {

    private final SandboxPaymentGateway gateway;

    public SandboxGatewayController(SandboxPaymentGateway gateway) {
        this.gateway = gateway;
    }

    @GetMapping("/{sessionId}")
    public String page(@PathVariable String sessionId, Model model) {
        Optional<SandboxSession> session = gateway.find(sessionId);
        if (session.isEmpty()) {
            model.addAttribute("message", "Платіжну сесію не знайдено");
            return "gateway/error";
        }
        SandboxSession s = session.get();
        if (!"CREATED".equals(s.status()) || gateway.isExpired(s)) {
            return "redirect:" + returnUrl(s);
        }
        fillModel(model, s, null);
        return "gateway/checkout";
    }

    @PostMapping("/{sessionId}/pay")
    public String pay(@PathVariable String sessionId,
                      @RequestParam(defaultValue = "") String cardNumber,
                      @RequestParam(defaultValue = "") String expiry,
                      @RequestParam(defaultValue = "") String cvc,
                      @RequestParam(defaultValue = "") String holder,
                      Model model) {
        Optional<SandboxSession> session = gateway.find(sessionId);
        if (session.isEmpty()) {
            model.addAttribute("message", "Платіжну сесію не знайдено");
            return "gateway/error";
        }
        SandboxSession s = session.get();
        if (!"CREATED".equals(s.status()) || gateway.isExpired(s)) {
            return "redirect:" + returnUrl(s);
        }
        String error = validateCard(cardNumber, expiry, cvc, holder);
        if (error != null) {
            fillModel(model, s, error);
            model.addAttribute("holder", holder);
            return "gateway/checkout";
        }
        SandboxSession result = gateway.authorize(s, cardNumber);
        return "redirect:" + returnUrl(result);
    }

    @PostMapping("/{sessionId}/cancel")
    public String cancel(@PathVariable String sessionId, Model model) {
        Optional<SandboxSession> session = gateway.find(sessionId);
        if (session.isEmpty()) {
            model.addAttribute("message", "Платіжну сесію не знайдено");
            return "gateway/error";
        }
        SandboxSession s = session.get();
        if ("CREATED".equals(s.status())) {
            s = gateway.cancel(s);
        }
        return "redirect:" + returnUrl(s);
    }

    private void fillModel(Model model, SandboxSession s, String error) {
        model.addAttribute("checkout", s);
        model.addAttribute("amount", Formats.money(s.amount()));
        model.addAttribute("error", error);
    }

    private static String returnUrl(SandboxSession s) {
        String separator = s.returnUrl().contains("?") ? "&" : "?";
        return s.returnUrl() + separator + "payment=" + s.merchantReference();
    }

    /** Перевірка формату даних картки (номер за алгоритмом Луна, термін дії, CVC). */
    static String validateCard(String cardNumber, String expiry, String cvc, String holder) {
        String digits = cardNumber.replaceAll("[\\s-]", "");
        if (!digits.matches("\\d{13,19}") || !luhn(digits)) {
            return "Некоректний номер картки";
        }
        if (!expiry.matches("(0[1-9]|1[0-2])\\s*/\\s*\\d{2}")) {
            return "Вкажіть термін дії у форматі ММ/РР";
        }
        String[] parts = expiry.split("/");
        YearMonth exp = YearMonth.of(2000 + Integer.parseInt(parts[1].trim()), Integer.parseInt(parts[0].trim()));
        if (exp.isBefore(YearMonth.now())) {
            return "Термін дії картки минув";
        }
        if (!cvc.matches("\\d{3,4}")) {
            return "CVC має містити 3 цифри";
        }
        if (holder.isBlank() || holder.length() > 100) {
            return "Вкажіть ім'я власника картки";
        }
        return null;
    }

    static boolean luhn(String digits) {
        int sum = 0;
        boolean dbl = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }
}
