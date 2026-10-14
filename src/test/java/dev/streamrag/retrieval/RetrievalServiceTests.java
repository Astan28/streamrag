package dev.streamrag.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import dev.streamrag.TestcontainersConfiguration;
import dev.streamrag.config.Embedder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Embeddings are unit vectors at a chosen angle; the question is always at 0 degrees. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RetrievalServiceTests {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	RetrievalService retrieval;

	@Autowired
	ChunkSearchRepository repository;

	@MockitoBean
	Embedder embedder;

	private UUID stream;

	@BeforeEach
	void setUp() {
		when(embedder.embed(anyString())).thenReturn(vector(0));
		stream = newStream();
	}

	@Test
	void vectorModeOrdersByCosineDistance() {
		insert(stream, 0, 60, "far");
		insert(stream, 1, 10, "near");
		insert(stream, 2, 30, "middle");

		assertThat(search("anything", SearchMode.VECTOR)).containsExactly("near", "middle", "far");
	}

	@Test
	void fullTextModeMatchesAnyWordOfAWholeQuestion() {
		insert(stream, 0, 10, "Zupełnie inny temat.");
		insert(stream, 1, 80, "Profesor pytał o kolokwium.");
		insert(stream, 2, 80, "Kolokwium to podstawa, profesor ogląda kolokwium.");

		// plainto_tsquery would require every word, including "powiedziano"
		assertThat(search("Co powiedziano, gdy profesor pytał o kolokwium?", SearchMode.FULL_TEXT))
				.containsExactlyInAnyOrder("Profesor pytał o kolokwium.",
						"Kolokwium to podstawa, profesor ogląda kolokwium.");
	}

	@Test
	void fullTextModeDoesNotHandlePolishInflection() {
		insert(stream, 0, 0, "Mówimy o profesorach.");

		assertThat(search("profesor", SearchMode.FULL_TEXT)).isEmpty();
	}

	@Test
	void hybridModePrefersChunksFoundByBothSearches() {
		insert(stream, 0, 5, "similar meaning");
		insert(stream, 1, 20, "similar meaning and the keyword kubernetes");
		insert(stream, 2, 40, "unrelated");

		assertThat(search("kubernetes", SearchMode.HYBRID)).first()
				.isEqualTo("similar meaning and the keyword kubernetes");
	}

	@ParameterizedTest
	@EnumSource
	void returnsAtMostFiveChunksOfTheRequestedStream(SearchMode mode) {
		UUID other = newStream();
		for (int i = 0; i < 8; i++) {
			insert(stream, i, 50 + i, "shared word mine" + i);
			insert(other, i, i, "shared word other" + i);
		}

		assertThat(search("shared", mode)).hasSize(5).allMatch(text -> text.contains("mine"));
	}

	@Test
	void findsEnoughRowsWhenCloserVectorsBelongToOtherStreams() {
		UUID other = newStream();
		for (int i = 0; i < 300; i++) {
			insert(other, i, i * 0.1, "other");
		}
		for (int i = 0; i < 20; i++) {
			insert(stream, i, 60 + i, "mine");
		}

		assertThat(repository.byVector(stream, vector(0), 20)).hasSize(20);
	}

	private List<String> search(String question, SearchMode mode) {
		return retrieval.search(stream, question, mode).stream().map(RetrievedChunk::text).toList();
	}

	private UUID newStream() {
		UUID id = UUID.randomUUID();
		jdbc.sql("INSERT INTO streams (id, file_name, status) VALUES (?, 'lecture.mp4', 'COMPLETED')").param(id).update();
		return id;
	}

	private void insert(UUID streamId, int index, double degrees, String text) {
		jdbc.sql("""
				INSERT INTO chunks (stream_id, chunk_index, start_ms, end_ms, text, embedding)
				VALUES (?, ?, 0, 1000, ?, CAST(? AS vector))
				""").params(streamId, index, text, Arrays.toString(vector(degrees))).update();
	}

	private static float[] vector(double degrees) {
		float[] vector = new float[1024];
		vector[0] = (float) Math.cos(Math.toRadians(degrees));
		vector[1] = (float) Math.sin(Math.toRadians(degrees));
		return vector;
	}
}
