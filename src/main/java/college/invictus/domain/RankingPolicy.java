package college.invictus.domain;

import java.util.List;

public interface RankingPolicy {
  record Entry(long teamId, String team, String title, List<Scorecard> reviews) {
    public Entry {
      reviews = List.copyOf(reviews);
    }

    public long total() {
      return reviews.stream().mapToLong(Scorecard::weighted).sum();
    }

    public long impact() {
      return reviews.stream().mapToLong(Scorecard::impact).sum();
    }

    public long execution() {
      return reviews.stream().mapToLong(Scorecard::execution).sum();
    }

    public double displayMean() {
      return reviews.isEmpty() ? 0 : (double) total() / reviews.size();
    }
  }

  /** Rank zero denotes an unreviewed project. */
  record Standing(int rank, Entry entry) {}

  List<Standing> rank(List<Entry> projects);
}
