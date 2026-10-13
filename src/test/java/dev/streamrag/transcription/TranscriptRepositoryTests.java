package dev.streamrag.transcription;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import dev.streamrag.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class TranscriptRepositoryTests {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TranscriptRepository repository;

	@Test
	void storesFragments() {
		UUID streamId = UUID.randomUUID();
		jdbc.sql("INSERT INTO streams (id, file_name, status) VALUES (?, 'lecture.mp4', 'COMPLETED')")
				.param(streamId)
				.update();
		var fragments = List.of(new TranscriptFragment(1_000, 2_500, "Zażółć gęślą jaźń."),
				new TranscriptFragment(2_500, 4_000, "Second."));

		repository.insert(streamId, fragments);

		assertThat(jdbc.sql("""
				SELECT start_ms, end_ms, text FROM transcript_segments WHERE stream_id = ? ORDER BY start_ms
				""").param(streamId).query(TranscriptFragment.class).list()).isEqualTo(fragments);
	}
}
