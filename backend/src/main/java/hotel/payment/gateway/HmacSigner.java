package hotel.payment.gateway;

import hotel.common.Tokens;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

/**
 * Підпис і перевірка повідомлень платіжного шлюзу (HMAC-SHA256).
 */
public final class HmacSigner {

    private HmacSigner() {
    }

    public static String sign(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 недоступний", e);
        }
    }

    public static boolean verify(String secret, String payload, String signature) {
        return signature != null && Tokens.constantTimeEquals(sign(secret, payload), signature.toLowerCase());
    }
}
