package com.example.gifserverv2.domain.score.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * 총점 → 1등 표 → 2등 표 순으로 비교하고, 셋이 같으면 공동 순위로 둔다(최종 결정은 전문교육부, #350).
 * 3등 표는 비교하지 않는다. 인기상(#352)도 같은 규칙을 쓴다.
 */
public final class VoteRanking {

    public static final Comparator<VoteTally> ORDER = Comparator
            .comparingInt(VoteTally::totalScore)
            .thenComparingInt(VoteTally::firstCount)
            .thenComparingInt(VoteTally::secondCount)
            .reversed();

    private VoteRanking() {
    }

    public static <T> List<RankedEntry<T>> rank(Collection<T> items,
                                                Function<? super T, VoteTally> tallyOf,
                                                Comparator<? super T> tieDisplayOrder) {
        return rankBy(items, tallyOf, Comparator.comparing(tallyOf, ORDER), tieDisplayOrder);
    }

    /**
     * rankingOrder 가 0 인 항목끼리 공동 순위로 묶는다. 인기상(#352)은 득표 → ORDER(심사 결과)를 넘긴다.
     */
    public static <T> List<RankedEntry<T>> rankBy(Collection<T> items,
                                                  Function<? super T, VoteTally> tallyOf,
                                                  Comparator<? super T> rankingOrder,
                                                  Comparator<? super T> tieDisplayOrder) {
        Objects.requireNonNull(rankingOrder, "rankingOrder");
        Objects.requireNonNull(tieDisplayOrder, "tieDisplayOrder");

        List<Scored<T>> scored = new ArrayList<>(items.size());
        for (T item : items) {
            scored.add(new Scored<>(item, Objects.requireNonNull(tallyOf.apply(item), "tally")));
        }
        scored.sort((a, b) -> {
            int byRanking = rankingOrder.compare(a.item(), b.item());
            return byRanking != 0 ? byRanking : tieDisplayOrder.compare(a.item(), b.item());
        });

        List<RankedEntry<T>> result = new ArrayList<>(scored.size());
        int groupStart = 0;
        while (groupStart < scored.size()) {
            int groupEnd = groupStart + 1;
            while (groupEnd < scored.size()
                    && rankingOrder.compare(scored.get(groupStart).item(), scored.get(groupEnd).item()) == 0) {
                groupEnd++;
            }
            boolean tied = groupEnd - groupStart > 1;
            for (int i = groupStart; i < groupEnd; i++) {
                Scored<T> entry = scored.get(i);
                result.add(new RankedEntry<>(entry.item(), entry.tally(), groupStart + 1, tied));
            }
            groupStart = groupEnd;
        }
        return result;
    }

    private record Scored<T>(T item, VoteTally tally) {
    }
}
