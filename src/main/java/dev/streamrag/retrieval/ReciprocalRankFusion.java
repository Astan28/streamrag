package dev.streamrag.retrieval;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Merges rankings by position only: {@code score = sum(1 / (k + rank))}. Cosine distance and full-text rank
 * have different scales, so their raw values cannot be added.
 */
final class ReciprocalRankFusion {

	static final int K = 60;

	private ReciprocalRankFusion() {
	}

	static <T> List<T> fuse(List<List<T>> rankings) {
		Map<T, Double> scores = new LinkedHashMap<>();
		for (List<T> ranking : rankings) {
			for (int i = 0; i < ranking.size(); i++) {
				scores.merge(ranking.get(i), 1.0 / (K + i + 1), Double::sum);
			}
		}
		// the sort is stable, so ties keep the order of the first ranking
		return scores.entrySet().stream()
				.sorted(Map.Entry.comparingByValue(Comparator.reverseOrder()))
				.map(Map.Entry::getKey)
				.toList();
	}
}
