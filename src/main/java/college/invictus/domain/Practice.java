package college.invictus.domain;

import java.util.List;

/** Original short lessons. The public catalogue deliberately excludes answer keys. */
public final class Practice {
  private Practice() {}

  public record Brief(String key, String title, String skills, String description, String deliverable) {}
  public record Question(String prompt, List<String> options) {}
  public record Lesson(String key, String title, String skill, String text, List<Question> questions) {}
  public record Review(int correct, String explanation) {}
  public record Result(int score, List<Review> review) {}
  private record Exercise(Question question, Review review) {}
  private record Unit(Lesson lesson, List<Review> answers) {}

  public static final List<Brief> BRIEFS = List.of(
      new Brief("night", "The last bus home", "Design, Research, Accessibility",
          "It’s 9:15 pm and a student has five minutes to catch the last bus. The connection is patchy and the usual stop has moved. Design the experience from unlocking the phone to boarding.",
          "Share a three-screen prototype. Show a stale arrival estimate, a step-free alternative and how someone can recover if the bus leaves early."),
      new Brief("queue", "Beat the lunch rush", "Java, SQL, Algorithms",
          "A campus café can prepare 12 orders every five minutes. Two counters accept orders at the same time. Show people a realistic pickup time without selling the same slot twice.",
          "Submit a repository or demo with a simulation of 40 concurrent orders. Document one failure mode, your invariant and how you tested it."),
      new Brief("water", "Every drop counts", "Analytics, SQL, Product",
          "A campus wants to cut water waste. Build a dashboard that helps a caretaker tell a leaking pipe from an unusually busy day. Use synthetic meter readings and label them clearly.",
          "Show the data, one chart and a rule that triggers an inspection. Explain when the rule gives a false alarm and how you would measure its cost."),
      new Brief("pitch", "A minute to fund it", "Strategy, Pitching, Product",
          "A student-run repair café needs repeat customers to stay open. Convince the college to fund a four-week pilot. You can spend ₹10,000. State your assumptions.",
          "Share a one-minute video or five slides. Include a specific audience, unit economics, a low-cost acquisition test and a decision threshold."));

  private static Exercise q(String prompt, String a, String b, String c, int answer, String why) {
    return new Exercise(new Question(prompt, List.of(a,b,c)), new Review(answer,why));
  }

  private static Unit unit(String key, String title, String skill, String text, Exercise... exercises) {
    var list = List.of(exercises);
    return new Unit(new Lesson(key, title, skill, text, list.stream().map(Exercise::question).toList()),
        list.stream().map(Exercise::review).toList());
  }

  private static final List<Unit> UNITS = List.of(
      unit("sql", "Find the missing rows", "SQL",
          "A LEFT JOIN keeps all rows on its left, adding NULLs where the right side has no match. To include customers with zero paid orders, put the paid condition in ON. COUNT(orders.id) ignores NULLs while COUNT(*) includes the placeholder row. Aggregate after choosing your unit of analysis.",
          q("One customer has no orders. After a left join, what is COUNT(orders.id) for that customer?", "1", "0", "NULL", 1, "The joined ID is NULL and COUNT(column) skips it."),
          q("Keep every customer and only match paid orders. Where should the status condition go?", "ON", "WHERE", "ORDER BY", 0, "WHERE would remove rows without a paid order."),
          q("One order has three line items. After joining the lines, how should you count orders?", "COUNT(*)", "SUM(order_id)", "COUNT(DISTINCT order_id)", 2, "Each distinct order ID should contribute once.")),
      unit("java", "Fix a disappearing key", "Java",
          "HashMap uses the key’s hash to locate a bucket, then equality to find the entry. Equal keys must have equal hashes. Mutating a field used in the hash can leave an entry in the wrong bucket. Prefer stable keys such as a String ID or a record with immutable components.",
          q("Two different Strings contain the same letters. Which test compares their content?", "a == b", "a.equals(b)", "a.length() == b.length()", 1, "String.equals compares the sequence of characters."),
          q("Two keys are equal according to equals. What must follow?", "They share an identity", "They are immutable", "Their hash codes match", 2, "The hashCode contract requires equal keys to hash alike."),
          q("A user changes their display name. Which key best preserves access to a cached profile?", "Stable account ID", "Display name", "Current email address", 0, "A stable identifier survives changes to profile fields.")),
      unit("design", "Design a recoverable form", "Design",
          "A form should preserve effort when something fails. Give each field a permanent label. When validation fails, keep valid entries, link the error to its field and tell the user how to fix it. Expose status changes in text so someone using a screen reader can follow along.",
          q("Which error gives the clearest next step?", "Invalid entry", "Enter a six-digit code", "Error 402", 1, "The instruction tells the reader exactly what to enter."),
          q("A network failure interrupts submission. What helps most?", "Keep entries and offer retry", "Clear everything", "Disable the form forever", 0, "People can recover without repeating work."),
          q("A field fails validation. Which signal works without colour perception?", "A red outline", "A lighter tint", "Linked text explaining the problem", 2, "A linked message conveys the error visually and to assistive technology.")),
      unit("product", "Choose a product metric", "Product",
          "Start with a user outcome and a time window. Activation might mean completing a first booking within seven days. Compare groups with the same observation window and keep a guardrail such as cancellations. An experiment needs a decision rule chosen before looking at results.",
          q("Of 200 signups, 50 finish booking in week one. What is activation?", "25%", "50%", "75%", 0, "50 divided by 200 is 0.25."),
          q("Which group has a complete seven-day observation window today?", "People joining today", "People joining yesterday", "People who joined eight days ago", 2, "Every member has had at least seven days."),
          q("Which guardrail catches low-quality bookings?", "Logo clicks", "Cancellation rate", "Screen width", 1, "People who book by mistake may cancel shortly afterwards.")),
      unit("algorithms", "Spot a sliding window", "Algorithms",
          "For the largest sum of k consecutive values, add the first k values once. Each shift removes the outgoing value and adds the incoming value. This makes the full scan linear. Initialise the best sum to the first window so negative inputs also work.",
          q("For [4, 2, 7, 1] with k = 2, what is the largest window sum?", "6", "8", "9", 2, "The sums are 6, 9 and 8."),
          q("How many windows of length 3 fit in 8 values?", "6", "5", "8", 0, "Start positions run from 0 to 5 inclusive."),
          q("Why is zero a bad initial best sum for [-4, -2, -1] with k = 2?", "It causes overflow", "It beats every actual sum", "It skips one input", 1, "The best valid sum is -3. Zero would win without representing a window.")),
      unit("analytics", "Read a funnel correctly", "Analytics",
          "Follow the same cohort through each step in order. A step conversion rate divides completions by entrants to that step. Overall conversion uses the original population. Distinguish a percentage point change from a relative change and check whether groups differ in composition.",
          q("100 visit, 60 start and 30 finish. What fraction of starters finish?", "30%", "50%", "60%", 1, "Divide 30 completions by 60 starts."),
          q("Conversion rises from 20% to 25%. What is the relative lift?", "25%", "5%", "20%", 0, "The five-point gain is one quarter of the original 20%."),
          q("Which comparison reduces a device-mix bias?", "Compare raw totals", "Use page views", "Compare within each device type", 2, "Separate device groups reveal whether a shift in audience explains the change.")));

  public static List<Lesson> lessons() {
    return UNITS.stream().map(Unit::lesson).toList();
  }

  public static Lesson lesson(String key) {
    return unitFor(key).lesson();
  }

  private static Unit unitFor(String key) {
    return UNITS.stream().filter(u -> u.lesson().key().equals(key)).findFirst()
        .orElseThrow(() -> new EventRuleException("Choose a listed practice track."));
  }

  public static Result grade(String key, List<Integer> choices) {
    var unit = unitFor(key);
    if (choices.size() != unit.answers().size() || choices.stream().anyMatch(i -> i == null || i < 0 || i > 2))
      throw new EventRuleException("Answer every question before checking your score.");
    int score = 0;
    for (int i = 0; i < choices.size(); i++) {
      if (choices.get(i) == unit.answers().get(i).correct()) score++;
    }
    return new Result(score, unit.answers());
  }
}
