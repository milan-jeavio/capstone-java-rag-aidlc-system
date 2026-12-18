SELECT jsonb_build_object(
  'table', 'document_chunks',
  'rowCount', (SELECT count(*) FROM document_chunks),
  'documentCount', (SELECT count(DISTINCT metadata->>'documentId') FROM document_chunks),
  'tableSize', pg_size_pretty(pg_total_relation_size('document_chunks')),
  'indexes', (SELECT COALESCE(jsonb_agg(indexname ORDER BY indexname), '[]'::jsonb)
              FROM pg_indexes WHERE tablename = 'document_chunks'),
  'embeddingDimensions', (SELECT atttypmod FROM pg_attribute
                          WHERE attrelid = 'document_chunks'::regclass AND attname = 'embedding'),
  'extensionVersion', (SELECT extversion FROM pg_extension WHERE extname = 'vector')
)::text;
