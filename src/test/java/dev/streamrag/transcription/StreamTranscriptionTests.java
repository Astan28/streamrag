package dev.streamrag.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import dev.streamrag.stream.HlsSegment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StreamTranscriptionTests {

	private final UUID streamId = UUID.randomUUID();
	private final Transcriber transcriber = mock();
	private final TranscriptRepository repository = mock();
	private final TranscriptSink sink = mock();
	private final List<TranscriptFragment> stored = new ArrayList<>();
	private final StreamTranscription transcription = new StreamTranscription(streamId, Path.of("."),
			mock(AudioExtractor.class), transcriber, repository, sink, Duration.ZERO);

	@BeforeEach
	void collectStoredFragments() {
		doAnswer(call -> stored.addAll(call.getArgument(1))).when(repository).insert(eq(streamId), any());
	}

	@Test
	void movesFragmentsToStreamTimeAndRemovesOverlapDuplicates() throws Exception {
		// "both" is spoken at 27.5-29.5 s, inside the 24-30 s overlap
		when(transcriber.transcribe(any()))
				.thenReturn(List.of(fragment(1_000, 3_000, "first"), fragment(27_500, 29_500, "both")))
				.thenReturn(List.of(fragment(3_500, 5_500, "both"), fragment(10_000, 11_000, " "),
						fragment(20_000, 22_000, "last")));

		play(8);

		assertThat(stored).containsExactly(fragment(1_000, 3_000, "first"), fragment(27_500, 29_500, "both"),
				fragment(44_000, 46_000, "last"));
	}

	@Test
	void removesTheSameSpeechSplitDifferentlyAroundTheBorder() throws Exception {
		// midpoints 26.95 s and 27.0 s fall on both sides of the 27 s border
		when(transcriber.transcribe(any()))
				.thenReturn(List.of(fragment(25_300, 28_600, "the first law of motion")))
				.thenReturn(List.of(fragment(1_500, 4_500, "first law of motion"),
						fragment(4_500, 6_200, "and the second")));

		play(8);

		assertThat(stored).containsExactly(fragment(25_300, 28_600, "the first law of motion"),
				fragment(28_500, 30_200, "and the second"));
	}

	@Test
	void retriesAFailedWindow() throws Exception {
		when(transcriber.transcribe(any()))
				.thenThrow(new IllegalStateException("1"))
				.thenThrow(new IllegalStateException("2"))
				.thenReturn(List.of(fragment(0, 1_000, "ok")));

		play(2);

		assertThat(stored).containsExactly(fragment(0, 1_000, "ok"));
		verify(sink).accept(stored, 12_000);
		verify(sink).finish();
	}

	@Test
	void skipsAWindowAfterThreeFailuresAndContinues() throws Exception {
		when(transcriber.transcribe(any()))
				.thenThrow(new IllegalStateException("1"), new IllegalStateException("2"), new IllegalStateException("3"))
				.thenReturn(List.of(fragment(10_000, 11_000, "second window")));

		play(7);

		verify(transcriber, times(4)).transcribe(any());
		assertThat(stored).containsExactly(fragment(34_000, 35_000, "second window"));
	}

	private void play(int segments) throws InterruptedException {
		for (int i = 0; i < segments; i++) {
			transcription.accept(new HlsSegment("s" + i, i * 6_000L, (i + 1) * 6_000L));
		}
		transcription.finish();
	}

	private static TranscriptFragment fragment(long startMs, long endMs, String text) {
		return new TranscriptFragment(startMs, endMs, text);
	}
}
