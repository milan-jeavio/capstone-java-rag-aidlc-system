package com.capstone.rag.ingestion;

import org.springframework.core.io.Resource;

/** One file of a batch. {@code expectedSha256} is optional (RAG-03). */
public record IngestionFile(Resource file, String documentId, String expectedSha256) {}
