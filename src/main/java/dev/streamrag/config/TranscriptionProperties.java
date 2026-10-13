package dev.streamrag.config;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param whisperUrl base URL of the whisper.cpp server
 * @param language   language code, or {@code auto} to detect it for every window
 * @param timeout    limit for one request; the first one after a server start is slow while CUDA warms up
 * @param retryDelay pause before another attempt
 */
@ConfigurationProperties("streamrag.transcription")
public record TranscriptionProperties(URI whisperUrl, String language, Duration timeout, Duration retryDelay) {
}
