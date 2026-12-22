package com.example.gifserverv2.domain.score.service;

import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class VoteRankingTest {

    @Test
    void 일등_5점_이등_3점_삼등_1점을_합산한다() {
        VoteTally tally = VoteTally.empty().plus(1).plus(1).plus(2).plus(3).plus(3).plus(3);

        assertThat(tally).isEqualTo(new VoteTally(16, 2, 1, 3));
        assertThat(VoteTally.ofCounts(2, 1, 3)).isEqualTo(tally);
        assertThat(tally.voteCount()).isEqualTo(6);
    }

    @Test
    void 일등_이등_삼등_밖의_칸은_거부한다() {
        assertThatThrownBy(() -> VoteTally.empty().plus(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VoteTally.empty().plus(4)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 총점이_높은_팀이_앞선다() {
        List<RankedEntry<String>> ranked = rank(Map.of(
                "A", VoteTally.ofCounts(0, 1, 0),
                "B", VoteTally.ofCounts(1, 0, 0),
                "C", VoteTally.ofCounts(0, 0, 1)));

        assertThat(ranked).extracting(RankedEntry::item, RankedEntry::rank, RankedEntry::tied)
                .containsExactly(tuple("B", 1, false), tuple("A", 2, false), tuple("C", 3, false));
    }

    @Test
    void 총점이_같으면_일등_표가_많은_팀이_앞선다() {
        // A: 3+3+1+1 = 8 (1등 0표), B: 5+3 = 8 (1등 1표)
        List<RankedEntry<String>> ranked = rank(Map.of(
                "A", VoteTally.ofCounts(0, 2, 2),
                "B", VoteTally.ofCounts(1, 1, 0)));

        assertThat(ranked).extracting(RankedEntry::item, RankedEntry::rank, RankedEntry::tied)
                .containsExactly(tuple("B", 1, false), tuple("A", 2, false));
        assertThat(ranked.get(0).tally().totalScore()).isEqualTo(ranked.get(1).tally().totalScore());
    }

    @Test
    void 총점과_일등_표가_같으면_이등_표가_많은_팀이_앞선다() {
        // A: 5+3+3 = 11, B: 5+3+1+1+1 = 11. 1등 표 1개로 같고 2등 표는 A가 많다
        List<RankedEntry<String>> ranked = rank(Map.of(
                "B", VoteTally.ofCounts(1, 1, 3),
                "A", VoteTally.ofCounts(1, 2, 0)));

        assertThat(ranked).extracting(RankedEntry::item, RankedEntry::rank, RankedEntry::tied)
                .containsExactly(tuple("A", 1, false), tuple("B", 2, false));
    }

    @Test
    void 총점_일등_이등_표가_모두_같으면_공동_순위이고_다음_순위는_건너뛴다() {
        List<RankedEntry<String>> ranked = rank(Map.of(
                "C", VoteTally.ofCounts(1, 1, 0),
                "A", VoteTally.ofCounts(1, 1, 0),
                "D", VoteTally.ofCounts(0, 1, 0),
                "B", VoteTally.ofCounts(2, 0, 0)));

        assertThat(ranked).extracting(RankedEntry::item, RankedEntry::rank, RankedEntry::tied)
                .containsExactly(
                        tuple("B", 1, false),
                        tuple("A", 2, true),
                        tuple("C", 2, true),
                        tuple("D", 4, false));
    }

    @Test
    void 표가_없는_팀이_여럿이면_모두_공동_꼴찌다() {
        List<RankedEntry<String>> ranked = rank(Map.of(
                "A", VoteTally.ofCounts(1, 0, 0),
                "B", VoteTally.empty(),
                "C", VoteTally.empty()));

        assertThat(ranked).extracting(RankedEntry::item, RankedEntry::rank, RankedEntry::tied)
                .containsExactly(tuple("A", 1, false), tuple("B", 2, true), tuple("C", 2, true));
    }

    @Test
    void 빈_입력은_빈_목록이다() {
        assertThat(rank(Map.of())).isEmpty();
    }

    @Test
    void 비교기는_삼등_표를_보지_않는다() {
        // 배점이 다른 투표(#352)에서도 총점·1등·2등이 같으면 공동 순위
        VoteTally a = new VoteTally(10, 1, 1, 0);
        VoteTally b = new VoteTally(10, 1, 1, 4);

        assertThat(VoteRanking.ORDER.compare(a, b)).isZero();
    }

    @Test
    void 앞선_기준이_같으면_심사_결과의_이등_표까지_보고_그래도_같으면_공동_순위다() {
        Map<String, Integer> popularVotes = Map.of("A", 10, "B", 10, "C", 10, "D", 3);
        Map<String, VoteTally> tallies = Map.of(
                "A", new VoteTally(8, 1, 1, 0),
                "B", new VoteTally(8, 1, 0, 3),
                "C", new VoteTally(8, 1, 0, 3),
                "D", new VoteTally(20, 4, 0, 0));
        Comparator<String> popularOrder = Comparator.<String>comparingInt(popularVotes::get).reversed()
                .thenComparing(tallies::get, VoteRanking.ORDER);

        List<RankedEntry<String>> ranked = VoteRanking.rankBy(
                tallies.keySet(), tallies::get, popularOrder, Comparator.naturalOrder());

        assertThat(ranked).extracting(RankedEntry::item, RankedEntry::rank, RankedEntry::tied)
                .containsExactly(
                        tuple("A", 1, false),
                        tuple("B", 2, true),
                        tuple("C", 2, true),
                        tuple("D", 4, false));
    }

    private static List<RankedEntry<String>> rank(Map<String, VoteTally> tallies) {
        return VoteRanking.rank(tallies.keySet(), tallies::get, Comparator.naturalOrder());
    }
}
