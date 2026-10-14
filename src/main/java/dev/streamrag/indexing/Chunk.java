package dev.streamrag.indexing;

record Chunk(int index, long startMs, long endMs, String text) {
}
