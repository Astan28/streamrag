package dev.streamrag.transcription;

import java.util.List;

import dev.streamrag.stream.HlsSegment;

/**
 * Consecutive segments transcribed together. Neighbouring windows overlap, so each one owns only the
 * fragments whose midpoint lies in {@code [ownedFromMs, ownedUntilMs)}.
 */
record AudioWindow(List<HlsSegment> segments, long ownedFromMs, long ownedUntilMs) {

	long startMs() {
		return segments.getFirst().startMs();
	}

	long endMs() {
		return segments.getLast().endMs();
	}

	boolean owns(TranscriptFragment fragment) {
		long midpoint = midpoint(fragment.startMs(), fragment.endMs());
		return midpoint >= ownedFromMs && midpoint < ownedUntilMs;
	}

	static long midpoint(long startMs, long endMs) {
		return startMs + (endMs - startMs) / 2;
	}
}
