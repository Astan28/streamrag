package dev.streamrag.retrieval;

public record RetrievedChunk(long id, long startMs, long endMs, String text) {
}
