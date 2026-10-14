package dev.streamrag.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class ReciprocalRankFusionTests {

	@Test
	void prefersItemsFoundByBothRankings() {
		// b: 1/62 + 1/61, a: 1/61, c: 1/63 + 1/62, d: 1/63
		assertThat(ReciprocalRankFusion.fuse(List.of(List.of("a", "b", "c"), List.of("b", "c", "d"))))
				.containsExactly("b", "c", "a", "d");
	}

	@Test
	void keepsTheOrderOfASingleRanking() {
		assertThat(ReciprocalRankFusion.fuse(List.of(List.of("a", "b"), List.of()))).containsExactly("a", "b");
	}

	@Test
	void breaksTiesInFavourOfTheFirstRanking() {
		assertThat(ReciprocalRankFusion.fuse(List.of(List.of("a"), List.of("b")))).containsExactly("a", "b");
	}
}
