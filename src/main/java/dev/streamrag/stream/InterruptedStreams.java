package dev.streamrag.stream;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * FFmpeg dies with the application, so whatever was in progress at startup can no longer finish. Not used by the
 * evaluation, which may run next to a live application.
 */
@Component
@Profile("!eval")
class InterruptedStreams {

	private static final Logger log = LoggerFactory.getLogger(InterruptedStreams.class);

	private final StreamRepository repository;

	InterruptedStreams(StreamRepository repository) {
		this.repository = repository;
	}

	@PostConstruct
	void markAsFailed() {
		int count = repository.failUnfinished();
		if (count > 0) {
			log.warn("Marked {} interrupted stream(s) as FAILED", count);
		}
	}
}
