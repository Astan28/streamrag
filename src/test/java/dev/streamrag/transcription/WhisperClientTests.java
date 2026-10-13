package dev.streamrag.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.URI;
import java.time.Duration;

import dev.streamrag.config.TranscriptionProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

class WhisperClientTests {

	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
	private final WhisperClient client = new WhisperClient(builder,
			new TranscriptionProperties(URI.create("http://whisper"), "auto", Duration.ofSeconds(1), Duration.ZERO));

	@Test
	void convertsSecondsToMillisecondsAndTrimsText() {
		server.expect(requestTo("http://whisper/inference")).andRespond(withSuccess("""
				{"task": "transcribe", "language": "polish", "duration": 30.0, "segments": [
				  {"id": 0, "start": 4.5, "end": 8.01, "text": " Dzień dobry.", "tokens": [1], "words": []}]}
				""", MediaType.APPLICATION_JSON));

		assertThat(client.transcribe(new byte[] {1}))
				.containsExactly(new TranscriptFragment(4_500, 8_010, "Dzień dobry."));
	}

	@Test
	void reportsServerErrors() {
		server.expect(requestTo("http://whisper/inference")).andRespond(withServerError());

		assertThatExceptionOfType(RestClientException.class).isThrownBy(() -> client.transcribe(new byte[] {1}));
	}
}
