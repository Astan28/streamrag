package dev.streamrag.answer;

import java.util.List;

/** @param answer empty when the transcript does not contain an answer */
public record Answer(boolean answerable, String answer, List<Citation> citations) {

	public record Citation(long startMs, long endMs, String text) {
	}

	static Answer unanswerable() {
		return new Answer(false, "", List.of());
	}
}
