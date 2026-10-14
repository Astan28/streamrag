package dev.streamrag.transcription;

import java.util.List;
import java.util.UUID;

/** Receives the transcript of one stream, in order and from a single thread. */
public interface TranscriptSink {

	/** @param transcribedUntilMs everything before this point is final, also when nobody spoke */
	void accept(List<TranscriptFragment> fragments, long transcribedUntilMs);

	/** Called once, after the last fragment. */
	void finish();

	interface Factory {

		TranscriptSink open(UUID streamId);
	}
}
