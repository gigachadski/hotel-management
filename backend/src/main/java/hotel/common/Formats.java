package hotel.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Форматування сум і дат для листів та повідомлень (українська локаль).
 */
public final class Formats {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private Formats() {
    }

    public static String money(BigDecimal amount) {
        if (amount == null) {
            return "0,00 грн";
        }
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("uk-UA"));
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        DecimalFormat format = new DecimalFormat("#,##0.00", symbols);
        return format.format(amount.setScale(2, RoundingMode.HALF_UP)) + " грн";
    }

    public static String date(LocalDate date) {
        return date == null ? "" : DATE.format(date);
    }

    /** Відмінювання слова «ніч» для числа. */
    public static String nights(int n) {
        int mod100 = n % 100;
        int mod10 = n % 10;
        String word;
        if (mod100 >= 11 && mod100 <= 14) {
            word = "ночей";
        } else if (mod10 == 1) {
            word = "ніч";
        } else if (mod10 >= 2 && mod10 <= 4) {
            word = "ночі";
        } else {
            word = "ночей";
        }
        return n + " " + word;
    }
}
