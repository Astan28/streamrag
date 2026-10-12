package dev.streamrag.stream;

/** @param indexedUntilMs end of the last searchable chunk, 0 when nothing is indexed yet */
public record StreamInfo(StreamStatus status, long indexedUntilMs) {
}
