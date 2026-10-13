package dev.streamrag.transcription;

/** A piece of text with its position in the whole stream or, before shifting, in one window. */
public record TranscriptFragment(long startMs, long endMs, String text) {

	TranscriptFragment shiftedBy(long offsetMs) {
		return new TranscriptFragment(startMs + offsetMs, endMs + offsetMs, text);
	}

	/**
	 * Whether both cover mostly the same speech. Whisper may split the same words differently in two
	 * windows, so on each side of the border a fragment can have its midpoint in its own window.
	 */
	boolean repeats(TranscriptFragment previous) {
		if (previous == null) {
			return false;
		}
		long shared = Math.min(endMs, previous.endMs) - Math.max(startMs, previous.startMs);
		long shorter = Math.min(endMs - startMs, previous.endMs - previous.startMs);
		return shared > 0 && shared * 2 > shorter;
	}
}
