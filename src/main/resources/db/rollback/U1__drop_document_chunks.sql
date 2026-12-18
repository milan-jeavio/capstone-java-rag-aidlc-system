-- Manual down step for V1 (Flyway Community does not run undo files). Leaves the vector extension in place.
DROP INDEX IF EXISTS idx_document_chunks_document_id;
DROP INDEX IF EXISTS idx_document_chunks_embedding;
DROP TABLE IF EXISTS document_chunks;
