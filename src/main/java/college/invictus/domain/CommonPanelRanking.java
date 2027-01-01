package college.invictus.domain;

import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class CommonPanelRanking implements RankingPolicy {
  @Override
  public List<Standing> rank(List<Entry> projects) {
    return rank(projects, 40, 40, 20);
  }

  @Override
  public List<Standing> rank(
      List<Entry> projects, int impactWeight, int executionWeight, int originalityWeight) {
    var sorted = new ArrayList<>(projects);
    Comparator<Entry> cmp = (a, b) -> compareScores(a, b, impactWeight, executionWeight, originalityWeight);
    sorted.sort(cmp.thenComparing(Entry::team, String.CASE_INSENSITIVE_ORDER));
    var result = new ArrayList<Standing>();
    Entry previous = null;
    int rank = 0;
    for (Entry entry : sorted) {
      if (entry.reviews().isEmpty()) rank = 0;
      else if (previous == null || compareScores(previous, entry, impactWeight, executionWeight, originalityWeight) != 0) {
        rank = result.size() + 1;
      }
      result.add(new Standing(rank, entry));
      previous = entry;
    }
    return List.copyOf(result);
  }

  private int compareScores(
      Entry a, Entry b, int impactWeight, int executionWeight, int originalityWeight) {
    int ac = a.reviews().size(), bc = b.reviews().size();
    if (ac == 0 || bc == 0) return Integer.compare(bc, ac);
    // Cross-products compare exact rational means, including partially reviewed projects.
    int order = Long.compare(
        b.totalThousandths(impactWeight, executionWeight, originalityWeight) * ac,
        a.totalThousandths(impactWeight, executionWeight, originalityWeight) * bc);
    if (order == 0) order = Long.compare(b.impact() * ac, a.impact() * bc);
    if (order == 0) order = Long.compare(b.execution() * ac, a.execution() * bc);
    return order;
  }
}
