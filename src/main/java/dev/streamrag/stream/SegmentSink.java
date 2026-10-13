package dev.streamrag.stream;

import java.nio.file.Path;
import java.util.UUID;

/** Receives the finished segments of one stream, in order and from a single thread. */
public interface SegmentSink {

	void accept(HlsSegment segment) throws InterruptedException;

	/** Called once, after the last segment. */
	void finish() throws InterruptedException;

	interface Factory {

		SegmentSink open(UUID streamId, Path segmentDir);
	}
}
