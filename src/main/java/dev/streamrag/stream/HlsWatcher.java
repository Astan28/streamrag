package dev.streamrag.stream;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Polls a growing playlist and hands over new segments. The sink runs on the polling thread: an event
 * playlist keeps every segment, so a slow sink only delays the next poll and nothing is lost.
 */
class HlsWatcher {

	private final Path playlistFile;
	private final Duration pollInterval;

	HlsWatcher(Path playlistFile, Duration pollInterval) {
		this.playlistFile = playlistFile;
		this.pollInterval = pollInterval;
	}

	/** Returns after the end of the playlist; fails if the producer stops before writing it. */
	void watch(BooleanSupplier producerAlive, SegmentSink sink) throws IOException, InterruptedException {
		int processed = 0;
		while (true) {
			// checked before reading, so the last write of a producer that just stopped is not missed
			boolean alive = producerAlive.getAsBoolean();
			if (Files.exists(playlistFile)) {
				HlsPlaylist playlist = HlsPlaylist.parse(Files.readString(playlistFile));
				List<HlsSegment> segments = playlist.segments();
				for (HlsSegment segment : segments.subList(processed, segments.size())) {
					sink.accept(segment);
				}
				processed = segments.size();
				if (playlist.ended()) {
					sink.finish();
					return;
				}
			}
			if (!alive) {
				throw new IOException("Producer stopped before the end of the playlist");
			}
			Thread.sleep(pollInterval);
		}
	}
}
