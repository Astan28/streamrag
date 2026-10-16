package dev.streamrag.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Arrays;
import java.util.UUID;

import dev.streamrag.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class EvaluationRepositoryTests {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	EvaluationRepository repository;

	@Test
	void measuresFromTheEndOfSpeechToTheFirstChunkContainingIt() {
		UUID stream = UUID.randomUUID();
		jdbc.sql("INSERT INTO streams (id, file_name, status, created_at) VALUES (?, 'latency.mp4', 'COMPLETED', '2026-01-01 12:00:00Z')")
				.param(stream).update();
		insertFragment(stream, 0, 10_000);
		insertFragment(stream, 38_000, 40_000);
		insertChunk(stream, 0, 0, 45_000, "2026-01-01 12:01:00Z");
		insertChunk(stream, 1, 35_000, 80_000, "2026-01-01 12:01:40Z");

		var latency = repository.latency(stream);

		// 60 - 10 = 50 s and 60 - 40 = 20 s; the later chunk with the second fragment does not count
		assertThat(latency.fragments()).isEqualTo(2);
		assertThat(latency.medianSeconds()).isCloseTo(35, within(0.001));
		assertThat(latency.p95Seconds()).isCloseTo(48.5, within(0.001));
		assertThat(repository.latestCompletedStream("latency.mp4")).contains(stream);
	}

	private void insertFragment(UUID stream, long startMs, long endMs) {
		jdbc.sql("INSERT INTO transcript_segments (stream_id, start_ms, end_ms, text) VALUES (?, ?, ?, 'x')")
				.params(stream, startMs, endMs).update();
	}

	private void insertChunk(UUID stream, int index, long startMs, long endMs, String indexedAt) {
		jdbc.sql("""
				INSERT INTO chunks (stream_id, chunk_index, start_ms, end_ms, text, embedding, indexed_at)
				VALUES (?, ?, ?, ?, 'x', CAST(? AS vector), CAST(? AS timestamptz))
				""").params(stream, index, startMs, endMs, Arrays.toString(new float[1024]), indexedAt).update();
	}
}
