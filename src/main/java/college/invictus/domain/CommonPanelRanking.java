package college.invictus.domain;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class CommonPanelRanking implements RankingPolicy {
  @Override
  public List<Standing> rank(List<Entry> projects) {
    var sorted = new ArrayList<>(projects);
    sorted.sort(
        ((Comparator<Entry>) this::compareScores)
            .thenComparing(Entry::team, String.CASE_INSENSITIVE_ORDER));
    var result = new ArrayList<Standing>();
    Entry previous = null;
    int rank = 0;
    for (Entry entry : sorted) {
      if (entry.reviews().isEmpty()) rank = 0;
      else if (previous == null || compareScores(previous, entry) != 0) rank = result.size() + 1;
      result.add(new Standing(rank, entry));
      previous = entry;
    }
    return List.copyOf(result);
  }

  private int compareScores(Entry a, Entry b) {
    int ac = a.reviews().size(), bc = b.reviews().size();
    if (ac == 0 || bc == 0) return Integer.compare(bc, ac);
    // Cross-products compare exact rational means, including partially reviewed projects.
    int order = Long.compare(b.total() * ac, a.total() * bc);
    if (order == 0) order = Long.compare(b.impact() * ac, a.impact() * bc);
    if (order == 0) order = Long.compare(b.execution() * ac, a.execution() * bc);
    return order;
  }
}
