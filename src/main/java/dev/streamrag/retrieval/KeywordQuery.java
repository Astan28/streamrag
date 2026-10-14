package dev.streamrag.retrieval;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Turns a question into a PostgreSQL {@code tsquery} that matches any of its meaningful words. */
final class KeywordQuery {

	private static final Set<String> STOP_WORDS = Set.of(
			// Polish
			"a", "aby", "ale", "albo", "być", "był", "była", "było", "były", "co", "czego", "czy", "czym", "dla",
			"do", "gdzie", "go", "i", "ich", "ile", "im", "jak", "jaka", "jaki", "jakie", "jako", "jest", "jego",
			"jej", "już", "kiedy", "kto", "która", "które", "którego", "której", "który", "lub", "ma", "mu", "na",
			"nad", "nie", "o", "od", "oraz", "po", "pod", "przez", "przy", "się", "są", "ta", "tak", "te", "tego",
			"tej", "ten", "to", "tu", "tym", "w", "we", "więc", "z", "za", "ze", "że",
			// English
			"an", "and", "are", "as", "at", "be", "by", "did", "does", "for", "from", "how", "in", "is", "it", "of",
			"on", "or", "that", "the", "this", "was", "were", "what", "when", "where", "which", "who", "why", "with");

	private KeywordQuery() {
	}

	/** Empty when nothing is left to search for. Only letters and digits get through, so no operator can. */
	static String from(String question) {
		return Arrays.stream(question.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
				.filter(word -> !word.isEmpty() && !STOP_WORDS.contains(word))
				.distinct()
				.collect(Collectors.joining(" | "));
	}
}
