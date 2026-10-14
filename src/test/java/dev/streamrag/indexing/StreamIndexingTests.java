package dev.streamrag.indexing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import dev.streamrag.TestcontainersConfiguration;
import dev.streamrag.transcription.TranscriptFragment;
import dev.streamrag.transcription.TranscriptSink;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class StreamIndexingTests {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TranscriptSink.Factory sinks;

	@MockitoBean
	EmbeddingModel embeddings;

	private final UUID streamId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		when(embeddings.embed(anyString())).thenReturn(new float[1024]);
		jdbc.sql("INSERT INTO streams (id, file_name, status) VALUES (?, 'lecture.mp4', 'COMPLETED')")
				.param(streamId)
				.update();
	}

	@Test
	void indexesDuringTheStreamAndDoesNotDuplicateWhenRepeated() {
		var speech = List.of(new TranscriptFragment(0, 25_000, "pierwszy"),
				new TranscriptFragment(25_000, 50_000, "drugi"));

		sinks.open(streamId).accept(speech, 51_000);
		sinks.open(streamId).accept(speech, 51_000);

		assertThat(texts()).containsExactly("pierwszy drugi");
	}

	@Test
	void skipsAChunkThatCannotBeEmbedded() {
		when(embeddings.embed("pierwszy")).thenThrow(new IllegalStateException("Ollama is down"));
		TranscriptSink sink = sinks.open(streamId);

		sink.accept(List.of(new TranscriptFragment(0, 5_000, "pierwszy")), 70_000);
		sink.accept(List.of(new TranscriptFragment(100_000, 105_000, "drugi")), 110_000);
		sink.finish();

		assertThat(texts()).containsExactly("drugi");
	}

	private List<String> texts() {
		return jdbc.sql("SELECT text FROM chunks WHERE stream_id = ? ORDER BY chunk_index")
				.param(streamId)
				.query(String.class)
				.list();
	}
}
