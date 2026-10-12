package dev.streamrag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class MigrationTests {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	HealthEndpoint health;

	@Test
	void createsTables() {
		var tables = jdbc.sql("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'")
				.query(String.class)
				.list();

		assertThat(tables).contains("streams", "transcript_segments", "chunks");
	}

	@Test
	void createsSearchIndexes() {
		var definitions = jdbc.sql("SELECT indexdef FROM pg_indexes WHERE tablename = 'chunks'")
				.query(String.class)
				.list();

		assertThat(definitions)
				.anyMatch(d -> d.contains("USING hnsw") && d.contains("vector_cosine_ops"))
				.anyMatch(d -> d.contains("USING gin") && d.contains("tsv"))
				.anyMatch(d -> d.contains("UNIQUE") && d.contains("stream_id, chunk_index"));
	}

	@Test
	void reportsHealthy() {
		assertThat(health.health().getStatus()).isEqualTo(Status.UP);
	}
}
