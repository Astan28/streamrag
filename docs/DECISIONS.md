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
