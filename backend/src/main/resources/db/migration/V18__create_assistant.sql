-- pgvector adds the column type vector and the operator <=>, which measures how far apart two meanings are.
CREATE EXTENSION IF NOT EXISTS vector;

-- One row per piece of a policy document. Spring AI's PgVectorStore reads and writes these four columns.
-- PolicyIndex fills the table from backend/src/main/resources/policies when the application starts.
CREATE TABLE document_chunks (
    id        UUID PRIMARY KEY,
    content   TEXT        NOT NULL,
    metadata  JSONB       NOT NULL,   -- document, section and the fingerprint of all documents
    embedding VECTOR(384) NOT NULL    -- all-MiniLM-L6-v2 gives 384 numbers. Another model needs a new column
);
-- HNSW finds near neighbours without comparing every row.
CREATE INDEX ix_document_chunks_embedding ON document_chunks USING hnsw (embedding vector_cosine_ops);

CREATE TABLE chatbot_conversations (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users (id),
    title      VARCHAR(80) NOT NULL,   -- the start of the first question
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_chatbot_conversations_user ON chatbot_conversations (user_id, updated_at DESC);

-- One question with its answer. Personal numbers are masked before anything is stored or sent.
CREATE TABLE chatbot_messages (
    id              UUID PRIMARY KEY,
    conversation_id UUID        NOT NULL REFERENCES chatbot_conversations (id) ON DELETE CASCADE,
    question        TEXT        NOT NULL,
    answer          TEXT        NOT NULL,
    kind            VARCHAR(20) NOT NULL CHECK (kind IN ('ANSWERED', 'PASSAGES', 'NOT_FOUND')),
    sources         JSONB       NOT NULL,   -- a copy, because the documents can change later
    created_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_chatbot_messages_conversation ON chatbot_messages (conversation_id, created_at);

-- Counted apart from the messages, so deleting a conversation does not give new questions.
CREATE TABLE chatbot_usage (
    user_id   UUID    NOT NULL REFERENCES users (id),
    day       DATE    NOT NULL,
    questions INTEGER NOT NULL,
    PRIMARY KEY (user_id, day)
);
