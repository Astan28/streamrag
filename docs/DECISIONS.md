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
