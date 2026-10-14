package dev.streamrag.answer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import dev.streamrag.TestcontainersConfiguration;
import dev.streamrag.config.Embedder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AnswerApiTests {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcClient jdbc;

	@MockitoBean
	Embedder embedder;

	@MockitoBean
	ChatModel chatModel;

	private final UUID stream = UUID.randomUUID();
	private final float[] vector = new float[1024];

	@BeforeEach
	void setUp() {
		vector[0] = 1;
		when(embedder.embed(anyString())).thenReturn(vector);
		when(chatModel.getOptions()).thenReturn(OllamaChatOptions.builder().model("fake").build());
		jdbc.sql("INSERT INTO streams (id, file_name, status) VALUES (?, 'lecture.mp4', 'COMPLETED')")
				.param(stream).update();
	}

	@Test
	void answersWithCitations() throws Exception {
		insertChunk();
		modelReplies("""
				{"answerable": true, "answer": "Zepsuł się mikrofon.", "citedFragments": [1, 7]}
				""");

		ask(stream, "Co się zepsuło?")
				.andExpect(status().isOk())
				.andExpect(content().json("""
						{"answerable": true, "answer": "Zepsuł się mikrofon.",
						 "citations": [{"startMs": 65000, "endMs": 110000, "text": "Mikrofon się zepsuł."}]}
						"""));
	}

	@Test
	void doesNotCallTheModelWhenNothingIsIndexed() throws Exception {
		ask(stream, "Co się zepsuło?")
				.andExpect(status().isOk())
				.andExpect(content().json("{\"answerable\": false, \"answer\": \"\", \"citations\": []}"));

		verify(chatModel, never()).call(any(Prompt.class));
	}

	@Test
	void reportsProblems() throws Exception {
		expectProblem(ask(UUID.randomUUID(), "Co się zepsuło?"), 404);
		expectProblem(ask(stream, " "), 400);
		expectProblem(ask(stream, "x".repeat(1_001)), 400);
		insertChunk();
		when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("Ollama is down"));
		expectProblem(ask(stream, "Co się zepsuło?"), 503);
	}

	private void insertChunk() {
		jdbc.sql("""
				INSERT INTO chunks (stream_id, chunk_index, start_ms, end_ms, text, embedding)
				VALUES (?, 0, 65000, 110000, 'Mikrofon się zepsuł.', CAST(? AS vector))
				""").params(stream, Arrays.toString(vector)).update();
	}

	private void modelReplies(String json) {
		when(chatModel.call(any(Prompt.class)))
				.thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(json)))));
	}

	private ResultActions ask(UUID streamId, String question) throws Exception {
		return mvc.perform(post("/api/streams/" + streamId + "/ask")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\": \"" + question + "\"}"));
	}

	private static void expectProblem(ResultActions result, int expected) throws Exception {
		result.andExpect(status().is(expected))
				.andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(expected));
	}
}
