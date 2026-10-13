package dev.streamrag.transcription;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import dev.streamrag.stream.HlsSegment;

/**
 * Groups segments into windows of five that share one segment with the next window. The middle of the
 * shared segment is the border between them.
 */
class WindowAssembler {

	static final int WINDOW_SEGMENTS = 5;

	private final List<HlsSegment> pending = new ArrayList<>();
	private long ownedFromMs = Long.MIN_VALUE;

	Optional<AudioWindow> add(HlsSegment segment) {
		pending.add(segment);
		if (pending.size() < WINDOW_SEGMENTS) {
			return Optional.empty();
		}
		long border = AudioWindow.midpoint(segment.startMs(), segment.endMs());
		var window = new AudioWindow(List.copyOf(pending), ownedFromMs, border);
		pending.clear();
		pending.add(segment);
		ownedFromMs = border;
		return Optional.of(window);
	}

	/**
	 * The rest of the stream. When it ends exactly on a window border this is only the shared segment, whose
	 * second half the previous window did not own.
	 */
	Optional<AudioWindow> finish() {
		if (pending.isEmpty()) {
			return Optional.empty();
		}
		var window = new AudioWindow(List.copyOf(pending), ownedFromMs, Long.MAX_VALUE);
		pending.clear();
		return Optional.of(window);
	}
}
