package hotel.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.stereotype.Service;
import hotel.config.AppProperties;
import hotel.user.User;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/**
 * Створення та перевірка JSON Web Token (HMAC-SHA256).
 * <p>
 * Використовуються два типи токенів:
 * <ul>
 *   <li>{@code access} — короткоживучий токен доступу до API, прив'язаний до сесії (claim {@code sid});</li>
 *   <li>{@code mfa} — проміжний токен між перевіркою пароля та введенням коду 2FA.</li>
 * </ul>
 */
@Service
public class JwtService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_MFA = "mfa";
    private static final String ISSUER = "hotel-pms";

    private final JWSSigner signer;
    private final JWSVerifier verifier;
    private final Duration accessTtl;
    private final Duration mfaTtl;
    private final Clock clock;

    public JwtService(AppProperties properties, Clock clock) {
        byte[] secret = properties.security().jwtSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("app.security.jwt-secret має містити щонайменше 32 байти");
        }
        try {
            this.signer = new MACSigner(secret);
            this.verifier = new MACVerifier(secret);
        } catch (JOSEException e) {
            throw new IllegalStateException("Некоректний секрет JWT", e);
        }
        this.accessTtl = properties.security().accessTokenTtl();
        this.mfaTtl = properties.security().mfaTokenTtl();
        this.clock = clock;
    }

    public Duration accessTtl() {
        return accessTtl;
    }

    public String createAccessToken(User user, UUID sessionId) {
        Instant now = clock.instant();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .claim("typ", TYPE_ACCESS)
                .claim("sid", sessionId.toString())
                .claim("role", user.getRole().name())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(accessTtl)))
                .build();
        return sign(claims);
    }

    public String createMfaToken(User user) {
        Instant now = clock.instant();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .claim("typ", TYPE_MFA)
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(mfaTtl)))
                .build();
        return sign(claims);
    }

    /**
     * Перевіряє підпис, термін дії та тип токена.
     *
     * @return claims токена або порожнє значення, якщо токен недійсний
     */
    public Optional<JWTClaimsSet> verify(String token, String expectedType) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(verifier)) {
                return Optional.empty();
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Date exp = claims.getExpirationTime();
            if (exp == null || exp.toInstant().isBefore(clock.instant())
                    || !ISSUER.equals(claims.getIssuer())
                    || !expectedType.equals(claims.getStringClaim("typ"))) {
                return Optional.empty();
            }
            return Optional.of(claims);
        } catch (ParseException | JOSEException e) {
            return Optional.empty();
        }
    }

    private String sign(JWTClaimsSet claims) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(signer);
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Не вдалося підписати JWT", e);
        }
    }
}
