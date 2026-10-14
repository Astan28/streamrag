package dev.streamrag.indexing;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import dev.streamrag.transcription.TranscriptFragment;

/**
 * Builds chunks of about 45 s from whole fragments. A new chunk repeats the last 10 s of the previous one, so
 * a thought cut at the border is complete in at least one of them. Silence closes a chunk early, because
 * a chunk never spans more than 60 s.
 */
class Chunker {

	static final long TARGET_MS = 45_000;
	static final long MAX_MS = 60_000;
	static final long OVERLAP_MS = 10_000;

	private final List<TranscriptFragment> pending = new ArrayList<>();
	/** How many leading fragments of {@link #pending} are already part of the previous chunk. */
	private int repeated;
	private int nextIndex;

	List<Chunk> add(TranscriptFragment fragment) {
		List<Chunk> closed = new ArrayList<>();
		if (!pending.isEmpty() && fragment.endMs() - startMs() > MAX_MS) {
			close().ifPresent(closed::add);
			// the overlap itself may be too far from this fragment
			while (!pending.isEmpty() && fragment.endMs() - startMs() > MAX_MS) {
				pending.removeFirst();
				repeated--;
			}
		}
		pending.add(fragment);
		if (endMs() - startMs() >= TARGET_MS) {
			close().ifPresent(closed::add);
		}
		return closed;
	}

	/** Closes a chunk that can no longer grow because nothing was said for too long. */
	Optional<Chunk> advanceTo(long timeMs) {
		return !pending.isEmpty() && timeMs - startMs() >= MAX_MS ? close() : Optional.empty();
	}

	Optional<Chunk> finish() {
		return close();
	}

	private Optional<Chunk> close() {
		if (pending.size() == repeated) {
			return Optional.empty();
		}
		String text = pending.stream().map(TranscriptFragment::text).collect(Collectors.joining(" "));
		var chunk = new Chunk(nextIndex++, startMs(), endMs(), text);
		pending.removeIf(fragment -> fragment.startMs() < chunk.endMs() - OVERLAP_MS);
		repeated = pending.size();
		return Optional.of(chunk);
	}

	private long startMs() {
		return pending.getFirst().startMs();
	}

	private long endMs() {
		return pending.getLast().endMs();
	}
}
