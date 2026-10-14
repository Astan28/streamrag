package dev.streamrag.indexing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import dev.streamrag.transcription.TranscriptFragment;
import org.junit.jupiter.api.Test;

class ChunkerTests {

	private final Chunker chunker = new Chunker();
	private final List<Chunk> chunks = new ArrayList<>();

	@Test
	void cutsContinuousSpeechIntoOverlappingChunks() {
		speak(0, 120, 5);
		finish();

		assertThat(chunks).extracting(Chunk::index).containsExactly(0, 1, 2, 3);
		assertThat(chunks).extracting(Chunk::startMs).containsExactly(0L, 35_000L, 70_000L, 105_000L);
		assertThat(chunks).extracting(Chunk::endMs).containsExactly(45_000L, 80_000L, 115_000L, 120_000L);
	}

	@Test
	void keepsFragmentsWhole() {
		speak(0, 48, 4);

		assertThat(chunks).singleElement().satisfies(chunk -> {
			assertThat(chunk.endMs()).isEqualTo(48_000);
			assertThat(chunk.text()).startsWith("w0 w4 w8").endsWith("w40 w44");
		});
	}

	@Test
	void neverSpansMoreThanSixtySeconds() {
		speak(0, 40, 5);
		add(41_000, 65_000, "long");
		finish();

		assertThat(chunks).allMatch(chunk -> chunk.endMs() - chunk.startMs() <= 60_000);
		assertThat(chunks.getFirst().endMs()).isEqualTo(40_000);
		assertThat(chunks.getLast().text()).isEqualTo("w30 w35 long");
	}

	@Test
	void silenceClosesAChunkWithoutWaitingForMoreSpeech() {
		speak(0, 10, 5);
		assertThat(chunker.advanceTo(59_000)).isEmpty();

		assertThat(chunker.advanceTo(60_000)).get().extracting(Chunk::endMs).isEqualTo(10_000L);
		assertThat(chunker.advanceTo(90_000)).as("nothing new").isEmpty();
		assertThat(chunker.finish()).isEmpty();
	}

	@Test
	void dropsTheOverlapAfterALongPause() {
		speak(0, 45, 5);
		add(200_000, 203_000, "later");
		finish();

		assertThat(chunks).hasSize(2);
		assertThat(chunks.getLast()).isEqualTo(new Chunk(1, 200_000, 203_000, "later"));
	}

	@Test
	void lastChunkMayBeShort() {
		speak(0, 5, 5);
		finish();

		assertThat(chunks).containsExactly(new Chunk(0, 0, 5_000, "w0"));
	}

	private void speak(int fromSeconds, int untilSeconds, int fragmentSeconds) {
		for (int s = fromSeconds; s < untilSeconds; s += fragmentSeconds) {
			add(s * 1_000L, (s + fragmentSeconds) * 1_000L, "w" + s);
		}
	}

	private void add(long startMs, long endMs, String text) {
		chunks.addAll(chunker.add(new TranscriptFragment(startMs, endMs, text)));
	}

	private void finish() {
		chunker.finish().ifPresent(chunks::add);
	}
}
