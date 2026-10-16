package dev.streamrag.evaluation;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.streamrag.answer.AnswerService;
import dev.streamrag.evaluation.QuestionSet.Question;
import dev.streamrag.retrieval.RetrievalService;
import dev.streamrag.retrieval.RetrievedChunk;
import dev.streamrag.retrieval.SearchMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Measures the last completed live run of the evaluated file and writes {@code eval/results.md}. */
@Component
@Profile("eval")
class EvaluationRunner implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(EvaluationRunner.class);
	private static final Path QUESTIONS = Path.of("eval", "questions.json");
	private static final Path RESULTS = Path.of("eval", "results.md");

	private final EvaluationRepository repository;
	private final RetrievalService retrieval;
	private final AnswerService answers;
	private final JsonMapper json;
	private final String chatModel;
	private final String embeddingModel;

	EvaluationRunner(EvaluationRepository repository, RetrievalService retrieval, AnswerService answers, JsonMapper json,
			@Value("${spring.ai.ollama.chat.model}") String chatModel,
			@Value("${spring.ai.ollama.embedding.model}") String embeddingModel) {
		this.repository = repository;
		this.retrieval = retrieval;
		this.answers = answers;
		this.json = json;
		this.chatModel = chatModel;
		this.embeddingModel = embeddingModel;
	}

	@Override
	public void run(ApplicationArguments args) throws Exception {
		QuestionSet questions = json.readValue(Files.readString(QUESTIONS), QuestionSet.class);
		questions.validate();
		if (!questions.verified()) {
			throw new IllegalStateException(
					"Check every question against the recording first, then set \"verified\": true in " + QUESTIONS);
		}
		UUID streamId = repository.latestCompletedStream(questions.fileName())
				.orElseThrow(() -> new IllegalStateException("No completed stream of " + questions.fileName()));

		Files.writeString(RESULTS, evaluate(streamId, questions).toMarkdown());
		log.info("Evaluated stream {}, results are in {}", streamId, RESULTS);
	}

	private EvaluationReport evaluate(UUID streamId, QuestionSet questions) {
		Map<SearchMode, RankingMetrics> metrics = new EnumMap<>(SearchMode.class);
		for (SearchMode mode : SearchMode.values()) {
			metrics.put(mode, new RankingMetrics(questions.answerable().stream()
					.map(question -> firstHit(question, retrieval.search(streamId, question.question(), mode)))
					.toList()));
		}
		int answered = countAnswered(streamId, questions.answerable());
		int refused = questions.unanswerable().size() - countAnswered(streamId, questions.unanswerable());
		return new EvaluationReport(LocalDate.now(), chatModel, embeddingModel, questions.answerable(), metrics, answered,
				refused, questions.unanswerable().size(), repository.latency(streamId));
	}

	private int countAnswered(UUID streamId, List<Question> questions) {
		return (int) questions.stream().filter(q -> answers.ask(streamId, q.question()).answerable()).count();
	}

	static int firstHit(Question question, List<RetrievedChunk> chunks) {
		for (int i = 0; i < chunks.size(); i++) {
			if (question.isHit(chunks.get(i).startMs(), chunks.get(i).endMs())) {
				return i + 1;
			}
		}
		return 0;
	}
}
