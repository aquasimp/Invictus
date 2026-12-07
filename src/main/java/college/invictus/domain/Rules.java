package college.invictus.domain;

import java.net.URI;
import java.util.Locale;

public final class Rules {
    private Rules() {}
    public static String text(String value, String label, int max) {
        String clean = value == null ? "" : value.strip();
        if (clean.isEmpty() || clean.length() > max || clean.chars().anyMatch(c -> c < 32 && c != 10 && c != 13 && c != 9))
            throw new EventRuleException(label + " must contain 1 to " + max + " characters.");
        return clean;
    }
    public static String email(String raw) {
        String value=text(raw,"Email",180).toLowerCase(Locale.ROOT);
        if (!value.matches("[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+")) throw new EventRuleException("Enter a valid email address.");
        try {
            new jakarta.mail.internet.InternetAddress(value, true).validate();
        } catch (jakarta.mail.internet.AddressException ex) {
            throw new EventRuleException("Enter a valid email address.");
        }
        return value;
    }
    public static String projectLink(String raw) {
        try {
            URI uri=URI.create(text(raw,"Project URL",600));
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost()!=null && uri.getUserInfo()==null) return uri.toASCIIString();
        } catch (IllegalArgumentException ignored) { }
        throw new EventRuleException("Enter a full HTTPS project URL.");
    }
}
