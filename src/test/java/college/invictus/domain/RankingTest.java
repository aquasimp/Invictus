package college.invictus.domain;

import static org.assertj.core.api.Assertions.*;
import college.invictus.domain.RankingPolicy.Entry;
import college.invictus.domain.RankingPolicy.Standing;
import java.util.List;
import org.junit.jupiter.api.Test;

class RankingTest {
    private final RankingPolicy policy = new CommonPanelRanking();

    private static Scorecard score(int impact, int execution, int originality) {
        return new Scorecard(impact, execution, originality, "Prototype demonstrated.");
    }

    @Test void rubricWeightsAndBounds() {
        assertThat(score(10, 5, 2).weighted()).isEqualTo(64);
        assertThat(score(0, 0, 0).weighted()).isZero();
        assertThat(score(10, 10, 10).weighted()).isEqualTo(100);
        assertThatThrownBy(() -> score(0, 11, 5)).isInstanceOf(EventRuleException.class);
        assertThatThrownBy(() -> score(-1, 2, 5)).isInstanceOf(EventRuleException.class);
        assertThatThrownBy(() -> new Scorecard(1, 2, 3, " ")).isInstanceOf(EventRuleException.class);
    }

    @Test void ranksOnMeansNotPanelSizeAndUsesCompetitionRanks() {
        var excellent = score(9, 9, 9);
        var a = new Entry(1, "Alpha", "A", List.of(excellent, excellent));
        var b = new Entry(2, "Beta", "B", List.of(excellent));
        var c = new Entry(3, "Cedar", "C", List.of(score(8, 8, 8)));
        var pending = new Entry(4, "Aardvark", "D", List.of());
        var result = policy.rank(List.of(c, b, pending, a));
        assertThat(result).extracting(Standing::entry).containsExactly(a, b, c, pending);
        assertThat(result).extracting(Standing::rank).containsExactly(1, 1, 3, 0);
    }

    @Test void resolvesEqualTotalsByImpactThenExecution() {
        var a = new Entry(1, "Zed", "A", List.of(score(8, 7, 6)));
        var b = new Entry(2, "Echo", "B", List.of(score(8, 6, 8)));
        var c = new Entry(3, "Ace", "C", List.of(score(7, 8, 6)));
        assertThat(policy.rank(List.of(c, b, a))).extracting(Standing::entry).containsExactly(a, b, c);
    }
}
