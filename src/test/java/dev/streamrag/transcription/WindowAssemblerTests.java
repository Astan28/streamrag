package dev.streamrag.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.List;

import dev.streamrag.stream.HlsSegment;
import org.junit.jupiter.api.Test;

class WindowAssemblerTests {

	@Test
	void sharesOneSegmentBetweenNeighbours() {
		assertThat(windows(11)).extracting(AudioWindow::startMs, AudioWindow::endMs).containsExactly(
				tuple(0L, 30_000L),
				tuple(24_000L, 54_000L),
				tuple(48_000L, 66_000L));
	}

	@Test
	void bordersLieInTheMiddleOfTheOverlap() {
		var windows = windows(11);

		assertThat(windows).extracting(AudioWindow::ownedFromMs).containsExactly(Long.MIN_VALUE, 27_000L, 51_000L);
		assertThat(windows).extracting(AudioWindow::ownedUntilMs).containsExactly(27_000L, 51_000L, Long.MAX_VALUE);
	}

	@Test
	void shortStreamIsOneWindowOwningEverything() {
		assertThat(windows(2)).singleElement()
				.matches(w -> w.ownedFromMs() == Long.MIN_VALUE && w.ownedUntilMs() == Long.MAX_VALUE);
	}

	@Test
	void coversTheTailWhenTheStreamEndsOnAWindowBorder() {
		var windows = windows(5);

		assertThat(windows).hasSize(2);
		assertThat(windows.getLast().startMs()).isEqualTo(24_000);
		assertThat(windows.getLast().ownedFromMs()).isEqualTo(27_000);
	}

	@Test
	void emptyStreamHasNoWindows() {
		assertThat(windows(0)).isEmpty();
	}

	@Test
	void everyFragmentBelongsToExactlyOneWindow() {
		var windows = windows(14);

		for (long start = 0; start < 84_000; start += 250) {
			var fragment = new TranscriptFragment(start, start + 1_500, "x");
			assertThat(windows.stream().filter(w -> w.owns(fragment))).as("fragment at %d", start).hasSize(1);
		}
	}

	private static List<AudioWindow> windows(int segmentCount) {
		var assembler = new WindowAssembler();
		var windows = new ArrayList<AudioWindow>();
		for (int i = 0; i < segmentCount; i++) {
			assembler.add(new HlsSegment("s" + i, i * 6_000L, (i + 1) * 6_000L)).ifPresent(windows::add);
		}
		assembler.finish().ifPresent(windows::add);
		return windows;
	}
}
