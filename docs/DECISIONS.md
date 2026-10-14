# Decisions

Format: choice, alternatives, reason.

## 001. Hand-written SQL instead of Spring AI `VectorStore`

- **Choice:** `JdbcClient` with our own schema and queries.
- **Alternatives:** Spring AI `PgVectorStore`; an external vector database.
- **Reason:** hybrid search (vector + full-text + RRF) needs control over both queries and the schema.

## 002. PostgreSQL with pgvector for both vectors and full-text

- **Choice:** `pgvector/pgvector:0.8.7-pg18`, HNSW (`vector_cosine_ops`) plus GIN on a generated `tsvector`.
- **Alternatives:** Qdrant, Elasticsearch/OpenSearch.
- **Reason:** one service holds transcripts, embeddings and keyword index, and the data volume is tiny.
- **Trade-off:** `simple` text search configuration, so no Polish stemming.

## 003. Spring Boot 4.2.1 with Spring AI 2.1.1

- **Choice:** the current stable pair offered by start.spring.io.
- **Alternatives:** Spring Boot 4.0 / 4.1.
- **Reason:** latest stable versions that are published as compatible.

## 004. Ollama runs natively, the database and app run in Compose

- **Choice:** containers reach Ollama through `host.docker.internal`.
- **Alternatives:** Ollama in Compose with GPU passthrough.
- **Reason:** Ollama and its models are already installed on the host; no duplicate downloads.
- **Trade-off:** a fresh clone needs Ollama installed and two models pulled.

## 005. `qwen3:8b` as the default chat model

- **Choice:** configurable through `spring.ai.ollama.chat.model`.
- **Alternatives:** `qwen3.5:9b` (about 6.6 GB), `qwen2.5-coder` (already installed, tuned for code).
- **Reason:** 5.2 GB leaves some headroom on an 8 GB GPU. Not yet measured; revisit in stage 4.

## 006. Re-encode video instead of copying it

- **Choice:** `libx264 -preset veryfast`, 30 fps, original resolution, a forced keyframe every 6 s.
- **Alternatives:** `-c:v copy`.
- **Reason:** HLS can only cut at keyframes, and copying keeps them wherever the source has them, so
  segments would have uneven lengths.
- **Trade-off:** CPU cost. In the app container on a Ryzen 5 7500F, synthetic 1080p60 video with motion and
  noise encoded at 2.47x real time, so one stream fits comfortably. Several at once may not.

## 007. HLS files are served by a controller, not as static resources

- **Choice:** `/hls/{uuid}/index.m3u8` and `/hls/{uuid}/segment_N.ts` only, with explicit MIME types.
- **Alternatives:** Spring static resource handler over the output folder; nginx.
- **Reason:** the route patterns accept nothing but a UUID and generated names, so traversal is impossible by
  construction. The playlist is `no-store` because it changes every 6 s; segments never change.

## 008. Streams do not survive an application restart

- **Choice:** on startup every `PROCESSING` stream becomes `FAILED`.
- **Alternatives:** resume FFmpeg from the last segment.
- **Reason:** FFmpeg stops with the application, and a live source could not be resumed anyway. Without this
  step the stream would look active forever.

## 009. hls.js is vendored

- **Choice:** `hls.js` 1.7.5 (light build) committed under `static/vendor`.
- **Alternatives:** CDN; WebJar.
- **Reason:** works offline, pins the version, adds no build dependency.

## 010. One active stream, enforced by the database

- **Choice:** a partial unique index on `streams (status) WHERE status = 'PROCESSING'`; a second start gets 409
  with the id of the running stream.
- **Alternatives:** a check in Java before the insert; a semaphore.
- **Reason:** check-then-insert lets two simultaneous requests through, the index does not. The limit protects
  the CPU (FFmpeg) and the GPU shared by Whisper and Ollama.

## 011. whisper.cpp server with `large-v3-turbo-q5_0` on CUDA

- **Choice:** the official `main-cuda` image pinned by digest, model and VAD downloaded by a one-shot service.
- **Alternatives:** `medium`, full-size `large-v3`, a hosted API.
- **Reason:** about 1 GB of VRAM, so the LLM still has room. A 30 s window took 0.3-3.5 s, against a new
  window every 24 s. The first request after start took 39 s, hence the 90 s timeout.
- **Trade-off:** Compose needs an NVIDIA GPU.

## 012. Voice activity detection is on

- **Choice:** Silero VAD built into whisper.cpp.
- **Reason:** for a silent 30 s window Whisper returned "Thank you."; with VAD it returned nothing.
  Invented text would become searchable and could be cited.

## 013. Midpoint rule plus an overlap check for duplicates

- **Choice:** the middle of the shared segment separates two windows and a fragment belongs to the window
  containing its midpoint. In addition, a fragment is dropped when more than half of it (or of the last stored
  fragment, whichever is shorter) covers the same time.
- **Alternatives:** the midpoint rule alone; merging by word timestamps or text similarity.
- **Reason:** the rule alone assumes both windows split speech identically. In a 100 s live test 2 of 4 borders
  still produced a clear duplicate.

## 014. Transcription runs on the thread that polls the playlist

- **Choice:** one thread: poll, extract audio, transcribe, store.
- **Alternatives:** a queue between a watcher and workers.
- **Reason:** the `event` playlist already is a durable queue. If Whisper is slow, the next poll simply finds
  more segments, in order.

## 015. Chunks of about 45 s with a 10 s overlap, closed early by silence

- **Choice:** close at 45 s, never exceed 60 s, repeat the last 10 s; cut only between Whisper fragments. A chunk
  also closes once 60 s have passed since its start, even if nobody speaks.
- **Alternatives:** fixed token counts; semantic chunking.
- **Reason:** time-based chunks give citations of a predictable length. Without the silence rule the last words
  before a long pause would stay unsearchable until someone speaks again.
- **Trade-off:** in sparse conversation chunks can be shorter than 30 s.

## 016. Indexing is idempotent through the chunk index

- **Choice:** `ON CONFLICT (stream_id, chunk_index) DO UPDATE`.
- **Reason:** chunking is deterministic, so repeating the same transcript overwrites the same rows.
