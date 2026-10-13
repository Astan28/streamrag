package dev.streamrag.transcription;

import java.util.List;

import dev.streamrag.config.TranscriptionProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/** Client of the whisper.cpp server. */
@Component
class WhisperClient implements Transcriber {

	record Response(List<Segment> segments) {
	}

	record Segment(double start, double end, String text) {
	}

	private final RestClient http;
	private final String language;

	@Autowired
	WhisperClient(TranscriptionProperties properties) {
		this(RestClient.builder().requestFactory(requestFactory(properties)), properties);
	}

	WhisperClient(RestClient.Builder builder, TranscriptionProperties properties) {
		this.http = builder.baseUrl(properties.whisperUrl()).build();
		this.language = properties.language();
	}

	@Override
	public List<TranscriptFragment> transcribe(byte[] wav) {
		var form = new LinkedMultiValueMap<String, Object>();
		form.add("file", new ByteArrayResource(wav) {
			@Override
			public String getFilename() {
				return "window.wav"; // without a file name the part is not sent as a file
			}
		});
		form.add("language", language);
		form.add("response_format", "verbose_json");
		form.add("no_language_probabilities", "true");
		// skip silence, for which Whisper otherwise makes up text
		form.add("vad", "true");
		// the server cuts fragments at 60 characters, by default even inside a word
		form.add("split_on_word", "true");

		Response response = http.post()
				.uri("/inference")
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.body(form)
				.retrieve()
				.body(Response.class);
		if (response == null || response.segments() == null) {
			throw new IllegalStateException("Whisper returned no segment list");
		}
		return response.segments().stream().map(WhisperClient::toFragment).toList();
	}

	private static TranscriptFragment toFragment(Segment segment) {
		long start = Math.max(0, Math.round(segment.start() * 1000));
		long end = Math.max(start, Math.round(segment.end() * 1000));
		return new TranscriptFragment(start, end, segment.text().strip());
	}

	private static SimpleClientHttpRequestFactory requestFactory(TranscriptionProperties properties) {
		var factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(properties.timeout());
		factory.setReadTimeout(properties.timeout());
		return factory;
	}
}
