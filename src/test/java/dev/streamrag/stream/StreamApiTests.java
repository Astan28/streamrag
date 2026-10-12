package dev.streamrag.stream;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.IntConsumer;

import dev.streamrag.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class StreamApiTests {

	@TempDir
	static Path temp;

	@Autowired
	MockMvc mvc;

	@Autowired
	HlsFiles hlsFiles;

	@Autowired
	StreamService service;

	@Autowired
	StreamRepository repository;

	@MockitoBean
	HlsTranscoder transcoder;

	@DynamicPropertySource
	static void folders(DynamicPropertyRegistry registry) {
		registry.add("streamrag.stream.media-dir", () -> temp.toString());
		registry.add("streamrag.stream.hls-dir", () -> temp.resolve("hls").toString());
	}

	@Test
	void startsStreamAndTracksItsStatus() throws Exception {
		Files.createFile(temp.resolve("lecture.mp4"));

		mvc.perform(start("lecture.mp4"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.streamId").isNotEmpty())
				.andExpect(jsonPath("$.playlistUrl", endsWith("/index.m3u8")));

		var outputDir = ArgumentCaptor.forClass(Path.class);
		var onExit = ArgumentCaptor.forClass(IntConsumer.class);
		verify(transcoder).start(any(), outputDir.capture(), onExit.capture());
		String id = outputDir.getValue().getFileName().toString();

		expectStatus(id, "PROCESSING");
		onExit.getValue().accept(1);
		expectStatus(id, "FAILED");
		onExit.getValue().accept(0);
		expectStatus(id, "COMPLETED");
	}

	@Test
	void failsStreamsInterruptedByRestart() throws Exception {
		UUID id = UUID.randomUUID();
		repository.insert(id, "lecture.mp4");

		service.failInterruptedStreams();

		expectStatus(id.toString(), "FAILED");
	}

	@Test
	void servesPlaylistAndSegmentsWithHlsTypes() throws Exception {
		UUID id = UUID.randomUUID();
		Path dir = Files.createDirectories(hlsFiles.directory(id));
		Files.writeString(dir.resolve("index.m3u8"), "#EXTM3U\n");
		Files.writeString(dir.resolve("segment_00000.ts"), "ts");
		Files.writeString(dir.resolve("private.txt"), "no");

		mvc.perform(get("/hls/" + id + "/index.m3u8"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("application/vnd.apple.mpegurl"))
				.andExpect(content().string("#EXTM3U\n"));
		mvc.perform(get("/hls/" + id + "/segment_00000.ts"))
				.andExpect(status().isOk())
				.andExpect(content().contentType("video/mp2t"));
		expectProblem(get("/hls/" + id + "/private.txt"), 404);
	}

	@Test
	void reportsErrorsAsProblemDetail() throws Exception {
		expectProblem(start("../secret.mp4"), 400);
		expectProblem(start("missing.mp4"), 404);
		expectProblem(get("/api/streams/" + UUID.randomUUID()), 404);
		expectProblem(get("/api/streams/not-a-uuid"), 400);
		expectProblem(get("/hls/" + UUID.randomUUID() + "/index.m3u8"), 404);
	}

	private static RequestBuilder start(String fileName) {
		return post("/api/streams")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"fileName\": \"" + fileName + "\"}");
	}

	private void expectStatus(String id, String expected) throws Exception {
		mvc.perform(get("/api/streams/" + id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value(expected))
				.andExpect(jsonPath("$.indexedUntilMs").value(0));
	}

	private void expectProblem(RequestBuilder request, int expected) throws Exception {
		mvc.perform(request)
				.andExpect(status().is(expected))
				.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(expected));
	}
}
