package dev.streamrag.config;

import java.util.List;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Embeds chunks and questions on the CPU. On an 8 GB GPU the embedding model and the LLM do not fit together,
 * so Ollama would unload one to load the other on every question.
 */
@Component
public class Embedder {

	private final EmbeddingModel model;
	private final OllamaEmbeddingOptions options;

	Embedder(EmbeddingModel model, @Value("${spring.ai.ollama.embedding.model}") String modelName) {
		this.model = model;
		this.options = OllamaEmbeddingOptions.builder().model(modelName).numGPU(0).build();
	}

	public float[] embed(String text) {
		return model.call(new EmbeddingRequest(List.of(text), options)).getResult().getOutput();
	}
}
