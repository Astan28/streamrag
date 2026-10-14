package dev.streamrag.answer;

import java.util.UUID;

import dev.streamrag.stream.StreamService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class AnswerController {

	private static final int MAX_QUESTION_LENGTH = 1_000;

	record AskRequest(String question) {
	}

	private final StreamService streams;
	private final AnswerService answers;

	AnswerController(StreamService streams, AnswerService answers) {
		this.streams = streams;
		this.answers = answers;
	}

	@PostMapping("/api/streams/{id}/ask")
	Answer ask(@PathVariable UUID id, @RequestBody AskRequest request) {
		String question = request.question();
		if (question == null || question.isBlank() || question.length() > MAX_QUESTION_LENGTH) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"question must have 1 to " + MAX_QUESTION_LENGTH + " characters");
		}
		streams.get(id); // 404 for an unknown stream
		return answers.ask(id, question.strip());
	}
}
