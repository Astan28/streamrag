package dev.streamrag.evaluation;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.streamrag.evaluation.EvaluationRepository.Latency;
import dev.streamrag.evaluation.QuestionSet.Question;
import dev.streamrag.retrieval.SearchMode;

/** The measured numbers and their Markdown form. */
record EvaluationReport(LocalDate date, String chatModel, String embeddingModel, List<Question> answerable,
		Map<SearchMode, RankingMetrics> retrieval, int answered, int refused, int unanswerable, Latency latency) {

	String toMarkdown() {
		var text = new StringBuilder("# Evaluation results\n\n");
		text.append("Generated on %s by the `eval` profile. Do not edit by hand.\n\n".formatted(date));
		text.append("Chat model: `%s`, embeddings: `%s`.\n\n".formatted(chatModel, embeddingModel));

		text.append("## Retrieval (%d answerable questions)\n\n".formatted(answerable.size()));
		text.append("| Mode | Recall@5 | MRR |\n|---|---|---|\n");
		retrieval.forEach((mode, metrics) -> text.append(format("| %s | %.3f | %.3f |\n", mode, metrics.recall(),
				metrics.meanReciprocalRank())));
		text.append("\nA hit is a chunk that overlaps the expected interval. Recall@5 is the share of questions with at least "
				+ "one hit in the top 5. MRR uses the first hit in the top 5 and counts a miss as 0.\n\n");

		text.append("Position of the first hit:\n\n| Question |");
		retrieval.keySet().forEach(mode -> text.append(" ").append(mode).append(" |"));
		text.append("\n|---|").append("---|".repeat(retrieval.size())).append("\n");
		for (int i = 0; i < answerable.size(); i++) {
			text.append("| ").append(answerable.get(i).id()).append(" |");
			for (RankingMetrics metrics : retrieval.values()) {
				int rank = metrics.ranks().get(i);
				text.append(" ").append(rank == 0 ? "miss" : rank).append(" |");
			}
			text.append("\n");
		}

		text.append("\n## Refusals (hybrid mode)\n\n| Measure | Result |\n|---|---|\n");
		text.append("| Correct refusals of unanswerable questions | %s |\n".formatted(share(refused, unanswerable)));
		text.append("| Answerable questions that got an answer | %s |\n".formatted(share(answered, answerable.size())));
		text.append("\nThe second row only says that an answer was given, not that it was correct.\n\n");

		text.append("## Latency from speech to searchable\n\n| Fragments | Median | p95 |\n|---|---|---|\n");
		text.append(format("| %d | %.1f s | %.1f s |\n", latency.fragments(), latency.medianSeconds(),
				latency.p95Seconds()));
		return text.toString();
	}

	private static String share(int count, int total) {
		return total == 0 ? "n/a" : format("%d/%d (%.0f%%)", count, total, 100.0 * count / total);
	}

	private static String format(String pattern, Object... values) {
		return String.format(Locale.ROOT, pattern, values);
	}
}
