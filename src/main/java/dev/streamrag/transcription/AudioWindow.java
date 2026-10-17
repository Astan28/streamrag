package dev.streamrag.transcription;

import java.util.List;

import dev.streamrag.stream.HlsSegment;

/**
 * Consecutive segments transcribed together. Neighbouring windows overlap. A fragment whose midpoint lies
 * after {@code ownedUntilMs} is left to the next window, which hears it with more context.
 */
record AudioWindow(List<HlsSegment> segments, long ownedUntilMs) {

	long startMs() {
		return segments.getFirst().startMs();
	}

	long endMs() {
		return segments.getLast().endMs();
	}

	boolean owns(TranscriptFragment fragment) {
		return midpoint(fragment.startMs(), fragment.endMs()) < ownedUntilMs;
	}

	static long midpoint(long startMs, long endMs) {
		return startMs + (endMs - startMs) / 2;
	}
}
