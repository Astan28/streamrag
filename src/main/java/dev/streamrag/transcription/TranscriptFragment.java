package dev.streamrag.transcription;

/** A piece of text with its position in the whole stream or, before shifting, in one window. */
public record TranscriptFragment(long startMs, long endMs, String text) {

	TranscriptFragment shiftedBy(long offsetMs) {
		return new TranscriptFragment(startMs + offsetMs, endMs + offsetMs, text);
	}
}
