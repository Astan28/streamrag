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

*Superseded by 023.*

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

## 017. Hybrid search with Reciprocal Rank Fusion

- **Choice:** 20 vector and 20 full-text candidates, `score = sum(1 / (60 + rank))`, top 5 go to the LLM.
- **Alternatives:** a weighted sum of normalised scores; a reranker model.
- **Reason:** cosine distance and `ts_rank` are on different scales. RRF needs only positions and no tuning.

## 018. Question words are joined with OR

- **Choice:** our own `tsquery` from letters and digits only, minus a short Polish and English stop word list.
- **Alternatives:** `plainto_tsquery` and `websearch_to_tsquery`, which join words with AND.
- **Reason:** a full question almost never appears word for word in one chunk. `ts_rank` still puts chunks with
  more matching words first.

## 019. Iterative HNSW scans

- **Choice:** `hnsw.iterative_scan = strict_order` on every connection.
- **Reason:** the `stream_id` filter is applied after the index scan. When the nearest vectors belong to other
  streams, a plain scan can return fewer than 20 rows; the iterative one keeps looking.

## 020. The model cites numbers, the backend adds times

- **Choice:** structured output `answerable`, `answer`, `citedFragments`. Unknown numbers are dropped, and an answer
  left without any valid citation becomes "no answer".
- **Alternatives:** let the model write `[mm:ss]` itself.
- **Reason:** a model can invent a time, but not a citation that passes this check. It can still cite a real
  fragment that does not support the answer; that is not verified.

## 021. Transcript text is treated as untrusted

- **Choice:** rules in the system message; fragments in the user message inside tags, with `<` and `>` escaped.
- **Reason:** anyone who speaks in the video controls that text. This lowers the risk of prompt injection but does not
  remove it. The model has no tools, so the worst case is a wrong answer.

## 022. Embeddings run on the CPU

- **Choice:** `num_gpu = 0` for BGE-M3, the GPU is left to Whisper and the LLM.
- **Alternatives:** everything on the GPU; a smaller LLM.
- **Reason:** with 8 GB Ollama had to swap BGE-M3 and Qwen on every question. Direct measurements: embedding plus
  chat took about 10 s with swapping and 4 s without.
- **Trade-off:** about 0.5 s per embedding, irrelevant for one chunk every 35 s or so. `Embedder` is the one class
  tied to Ollama.

## 023. Windows are joined by words, not by time

- **Choice:** a window stores the fragments whose midpoint lies before the middle of the shared segment. The next
  window looks for the last stored words in its own text and continues right after them, even inside a fragment. If
  no words match, it continues after the end time of the last stored fragment.
- **Alternatives:** the midpoint rule with an overlap check (013); cutting at word timestamps.
- **Reason:** 013 lost speech. Whisper split the shared 6 s differently in two windows, so a fragment could have its
  midpoint on the wrong side in both, or be dropped as a duplicate because it contained a short stored one. Replaying
  the same Whisper output of a 28 min talk against a transcript made in one pass, missing words fell from 297 to 177
  of 4631 and extra words from 127 to 122. The rest is mostly different wording between two Whisper runs.
- **Why not word timestamps:** with VAD on, whisper.cpp returned word times that do not count the removed silence,
  several seconds off the fragment times.
