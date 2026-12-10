package college.invictus.web;

import static college.invictus.domain.CampusEvent.EVENT_ZONE;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component("eventTime")
public class EventTime {
  public String format(Instant time, String pattern) {
    return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).withZone(EVENT_ZONE).format(time);
  }

  public String formatMillis(long millis, String pattern) {
    return format(Instant.ofEpochMilli(millis), pattern);
  }

  public static Instant fromLocal(String entered) {
    return LocalDateTime.parse(entered).atZone(EVENT_ZONE).toInstant();
  }

  public static LocalDate dateInIst(Instant time) {
    return LocalDate.ofInstant(time, EVENT_ZONE);
  }
}
