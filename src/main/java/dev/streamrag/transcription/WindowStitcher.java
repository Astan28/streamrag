package dev.streamrag.transcription;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Continues the transcript of one stream after the words already stored. Whisper splits and times the speech
 * shared by two windows differently in each of them, so the place to continue is found by the words
 * themselves. Time is only the fallback, for when both windows heard different words.
 */
class WindowStitcher {

	/** How many stored words to look for. */
	private static final int TAIL_WORDS = 12;
	/** The last stored words may be misheard, so the match may end this many words earlier. */
	private static final int MAX_UNMATCHED = 3;
	/** Word times are estimates, so the same word may be this far apart in two windows. */
	private static final long MAX_SHIFT_MS = 4_000;
	/** One common word proves little unless both windows also place it at the same time. */
	private static final long MAX_SINGLE_WORD_SHIFT_MS = 1_000;

	/** @param fragment index of the fragment the word comes from */
	private record Word(String text, String key, long timeMs, int fragment) {
	}

	private final List<Word> tail = new ArrayList<>();
	private long storedUntilMs = Long.MIN_VALUE;

	/** Returns the part of the window that is not stored yet. A fragment may lose its first words. */
	List<TranscriptFragment> newPart(List<TranscriptFragment> window) {
		List<Word> words = words(window);
		int next = continuation(words);
		List<TranscriptFragment> result = new ArrayList<>();
		while (next < words.size()) {
			Word first = words.get(next);
			TranscriptFragment source = window.get(first.fragment());
			boolean whole = next == 0 || words.get(next - 1).fragment() != first.fragment();
			List<String> texts = new ArrayList<>();
			for (; next < words.size() && words.get(next).fragment() == first.fragment(); next++) {
				texts.add(words.get(next).text());
			}
			long start = Math.max(whole ? source.startMs() : first.timeMs(), storedUntilMs);
			result.add(new TranscriptFragment(start, Math.max(start, source.endMs()), String.join(" ", texts)));
		}
		return result;
	}

	void stored(List<TranscriptFragment> fragments) {
		if (fragments.isEmpty()) {
			return;
		}
		tail.addAll(words(fragments));
		if (tail.size() > TAIL_WORDS) {
			tail.subList(0, tail.size() - TAIL_WORDS).clear();
		}
		storedUntilMs = fragments.getLast().endMs();
	}

	/** Index of the first word after the longest run of words that ends the stored text. */
	private int continuation(List<Word> words) {
		int best = -1;
		int bestLength = 0;
		long bestShift = Long.MAX_VALUE;
		for (int unmatched = 0; unmatched <= MAX_UNMATCHED && unmatched < tail.size(); unmatched++) {
			int tailEnd = tail.size() - 1 - unmatched;
			for (int end = 0; end < words.size(); end++) {
				int length = commonRun(words, end, tailEnd);
				long shift = Math.abs(words.get(end).timeMs() - tail.get(tailEnd).timeMs());
				boolean plausible = length > 1 ? shift <= MAX_SHIFT_MS
						: length == 1 && unmatched == 0 && shift <= MAX_SINGLE_WORD_SHIFT_MS;
				if (plausible && (length > bestLength || length == bestLength && shift < bestShift)) {
					best = Math.min(words.size(), end + 1 + unmatched);
					bestLength = length;
					bestShift = shift;
				}
			}
		}
		if (best >= 0) {
			return best;
		}
		int next = 0;
		while (next < words.size() && words.get(next).timeMs() < storedUntilMs) {
			next++;
		}
		return next;
	}

	private int commonRun(List<Word> words, int end, int tailEnd) {
		int length = 0;
		while (length <= end && length <= tailEnd
				&& words.get(end - length).key().equals(tail.get(tailEnd - length).key())) {
			length++;
		}
		return length;
	}

	/** Splits fragments into words, spreading them evenly over the time of their fragment. */
	private static List<Word> words(List<TranscriptFragment> fragments) {
		List<Word> words = new ArrayList<>();
		for (int i = 0; i < fragments.size(); i++) {
			TranscriptFragment fragment = fragments.get(i);
			String[] texts = fragment.text().strip().split("\\s+");
			long duration = fragment.endMs() - fragment.startMs();
			for (int w = 0; w < texts.length; w++) {
				String key = texts[w].toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
				words.add(new Word(texts[w], key, fragment.startMs() + duration * w / texts.length, i));
			}
		}
		return words;
	}
}
