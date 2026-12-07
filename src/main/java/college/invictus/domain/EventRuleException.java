package college.invictus.domain;

/** A recoverable rule rejection that can be explained to the person at the event desk. */
public class EventRuleException extends RuntimeException {
  public EventRuleException(String message) {
    super(message);
  }
}
