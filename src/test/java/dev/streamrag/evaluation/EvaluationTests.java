package dev.streamrag.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import dev.streamrag.evaluation.QuestionSet.Question;
import dev.streamrag.retrieval.RetrievedChunk;
import org.junit.jupiter.api.Test;

class EvaluationTests {

	private static final Question QUESTION = new Question(1, "?", "01:00", "01:30");

	@Test
	void aHitOverlapsTheExpectedInterval() {
		assertThat(QUESTION.isHit(50_000, 60_001)).isTrue();
		assertThat(QUESTION.isHit(65_000, 70_000)).isTrue();
		assertThat(QUESTION.isHit(15_000, 60_000)).as("only touches the start").isFalse();
		assertThat(QUESTION.isHit(90_000, 120_000)).as("only touches the end").isFalse();
	}

	@Test
	void findsThePositionOfTheFirstHit() {
		var miss = new RetrievedChunk(1, 0, 45_000, "");
		var hit = new RetrievedChunk(2, 35_000, 80_000, "");

		assertThat(EvaluationRunner.firstHit(QUESTION, List.of(miss, hit, hit))).isEqualTo(2);
		assertThat(EvaluationRunner.firstHit(QUESTION, List.of(miss))).isZero();
	}

	@Test
	void computesRecallAndMeanReciprocalRank() {
		var metrics = new RankingMetrics(List.of(1, 2, 0, 4));

		assertThat(metrics.recall()).isEqualTo(0.75);
		assertThat(metrics.meanReciprocalRank()).isCloseTo((1 + 0.5 + 0 + 0.25) / 4, within(1e-9));
	}

	@Test
	void rejectsReversedAndHalfOpenIntervals() {
		for (Question question : List.of(new Question(1, "?", "02:00", "01:00"), new Question(2, "?", "02:00", null),
				new Question(3, "?", null, "01:00"))) {
			var questions = new QuestionSet(true, "lecture.mp4", List.of(question));
			assertThatIllegalArgumentException().as("question %d", question.id()).isThrownBy(questions::validate);
		}
	}
}
