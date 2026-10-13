package dev.streamrag.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HlsWatcherTests {

	@TempDir
	Path temp;

	private final List<String> events = new ArrayList<>();

	private final SegmentSink sink = new SegmentSink() {
		@Override
		public void accept(HlsSegment segment) {
			events.add(segment.fileName() + "@" + segment.startMs());
		}

		@Override
		public void finish() {
			events.add("finish");
		}
	};

	@Test
	void passesEachSegmentOnceAsThePlaylistGrows() throws Exception {
		// the producer check runs once per poll, so it can play the role of FFmpeg
		var versions = new ArrayList<>(List.of("", segments(1), segments(1), segments(3), segments(4) + "#EXT-X-ENDLIST\n"));

		watcher().watch(() -> {
			String version = versions.removeFirst();
			if (!version.isEmpty()) {
				write(version);
			}
			return true;
		}, sink);

		assertThat(events).containsExactly("s0.ts@0", "s1.ts@6000", "s2.ts@12000", "s3.ts@18000", "finish");
	}

	@Test
	void failsWhenTheProducerDiesEarly() {
		write(segments(2));

		assertThatIOException().isThrownBy(() -> watcher().watch(() -> false, sink));
		assertThat(events).containsExactly("s0.ts@0", "s1.ts@6000");
	}

	private HlsWatcher watcher() {
		return new HlsWatcher(temp.resolve("index.m3u8"), Duration.ofMillis(1));
	}

	private void write(String content) {
		try {
			Files.writeString(temp.resolve("index.m3u8"), content);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static String segments(int count) {
		var content = new StringBuilder("#EXTM3U\n");
		for (int i = 0; i < count; i++) {
			content.append("#EXTINF:6.000000,\ns").append(i).append(".ts\n");
		}
		return content.toString();
	}
}
