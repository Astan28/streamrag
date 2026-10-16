package dev.streamrag.evaluation;

import java.util.List;

/** @param ranks for every question the position of the first relevant chunk, counted from 1, or 0 for a miss */
record RankingMetrics(List<Integer> ranks) {

	/** Share of questions with a relevant chunk among the results. */
	double recall() {
		return ranks.stream().mapToInt(rank -> rank > 0 ? 1 : 0).average().orElse(0);
	}

	/** Mean of {@code 1 / rank}; a miss counts as 0. */
	double meanReciprocalRank() {
		return ranks.stream().mapToDouble(rank -> rank > 0 ? 1.0 / rank : 0).average().orElse(0);
	}
}
