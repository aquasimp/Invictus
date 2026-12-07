package college.invictus.web;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component("eventTime")
public class EventTime {
  private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

  public String format(Instant time, String pattern) {
    return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(ZONE).format(time);
  }

  public String formatMillis(long millis, String pattern) {
    return format(Instant.ofEpochMilli(millis), pattern);
  }

  public static Instant fromLocal(String entered) {
    return LocalDateTime.parse(entered).atZone(ZONE).toInstant();
  }
}
