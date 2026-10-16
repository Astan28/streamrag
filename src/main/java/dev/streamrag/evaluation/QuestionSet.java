package dev.streamrag.evaluation;

import java.util.List;

/**
 * Content of {@code eval/questions.json}.
 *
 * @param verified set by a human after checking every question against the recording
 */
record QuestionSet(boolean verified, String fileName, List<Question> questions) {

	/** @param from start of the expected answer as {@code mm:ss}, null when the recording has no answer */
	record Question(int id, String question, String from, String to) {

		boolean answerable() {
			return from != null;
		}

		/** Whether a chunk overlaps the expected interval. */
		boolean isHit(long startMs, long endMs) {
			return startMs < toMillis(to) && endMs > toMillis(from);
		}
	}

	List<Question> answerable() {
		return questions.stream().filter(Question::answerable).toList();
	}

	List<Question> unanswerable() {
		return questions.stream().filter(question -> !question.answerable()).toList();
	}

	void validate() {
		for (Question question : questions) {
			boolean valid = question.answerable() ? question.to() != null && toMillis(question.from()) < toMillis(question.to())
					: question.to() == null;
			if (!valid) {
				throw new IllegalArgumentException("Question " + question.id() + " has an invalid interval");
			}
		}
	}

	static long toMillis(String time) {
		String[] parts = time.split(":");
		if (parts.length != 2) {
			throw new IllegalArgumentException("Expected mm:ss but got " + time);
		}
		return (Long.parseLong(parts[0]) * 60 + Long.parseLong(parts[1])) * 1_000;
	}
}
