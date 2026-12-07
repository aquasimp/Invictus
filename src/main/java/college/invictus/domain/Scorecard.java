package college.invictus.domain;

/** Every dimension uses the same anchored 0–10 scale. */
public record Scorecard(int impact, int execution, int originality, String feedback) {
  public Scorecard {
    if (!valid(impact) || !valid(execution) || !valid(originality))
      throw new EventRuleException("Each rubric score must be a whole number from 0 to 10.");
    feedback = Rules.text(feedback, "Feedback", 600);
  }

  private static boolean valid(int value) {
    return value >= 0 && value <= 10;
  }

  public int weighted() {
    return impact * 4 + execution * 4 + originality * 2;
  }
}
