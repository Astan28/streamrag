package dev.streamrag.stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import dev.streamrag.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
import org.springframework.test.web.servlet.ResultActions;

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
	InterruptedStreams interruptedStreams;

	@Autowired
	StreamRepository repository;

	@MockitoBean
	HlsTranscoder transcoder;

	@MockitoBean
	SegmentSink.Factory sinks;

	private final Process ffmpeg = mock();
	private final SegmentSink sink = mock();

	@DynamicPropertySource
	static void folders(DynamicPropertyRegistry registry) {
		registry.add("streamrag.stream.media-dir", () -> temp.toString());
		registry.add("streamrag.stream.hls-dir", () -> temp.resolve("hls").toString());
	}

	@BeforeEach
	void setUp() throws Exception {
		Files.writeString(temp.resolve("lecture.mp4"), "");
		when(transcoder.start(any(), any())).thenReturn(ffmpeg);
		when(sinks.open(any(), any())).thenReturn(sink);
	}

	@Test
	void completesAfterAllSegmentsAreProcessed() throws Exception {
		when(transcoder.start(any(), any())).thenAnswer(call -> {
			Path outputDir = call.getArgument(1);
			Files.writeString(outputDir.resolve("index.m3u8"), """
					#EXTM3U
					#EXTINF:6.0,
					segment_00000.ts
					#EXT-X-ENDLIST
					""");
			return ffmpeg; // the mock reports exit code 0
		});

		String id = startStream();

		awaitStatus(id, "COMPLETED");
		verify(sink).accept(new HlsSegment("segment_00000.ts", 0, 6_000));
		verify(sink).finish();
	}

	@Test
	void allowsOnlyOneActiveStream() throws Exception {
		when(ffmpeg.isAlive()).thenReturn(true);
		String id = startStream();
		expectStatus(id, "PROCESSING");

		expectProblem(start("lecture.mp4"), 409).andExpect(jsonPath("$.streamId").value(id));

		when(ffmpeg.isAlive()).thenReturn(false);
		awaitStatus(id, "FAILED");
		String next = startStream();
		assertThat(next).isNotEqualTo(id);
		awaitStatus(next, "FAILED");
	}

	@Test
	void failsStreamsInterruptedByRestart() throws Exception {
		UUID id = UUID.randomUUID();
		repository.insert(id, "lecture.mp4");

		interruptedStreams.markAsFailed();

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

	private String startStream() throws Exception {
		String response = mvc.perform(start("lecture.mp4"))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String id = JsonPath.read(response, "$.streamId");
		assertThat(JsonPath.<String>read(response, "$.playlistUrl")).isEqualTo("/hls/" + id + "/index.m3u8");
		return id;
	}

	private static RequestBuilder start(String fileName) {
		return post("/api/streams")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"fileName\": \"" + fileName + "\"}");
	}

	private void awaitStatus(String id, String expected) {
		await().untilAsserted(() -> expectStatus(id, expected));
	}

	private void expectStatus(String id, String expected) throws Exception {
		mvc.perform(get("/api/streams/" + id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value(expected))
				.andExpect(jsonPath("$.indexedUntilMs").value(0));
	}

	private ResultActions expectProblem(RequestBuilder request, int expected) throws Exception {
		return mvc.perform(request)
				.andExpect(status().is(expected))
				.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(expected));
	}
}
