package com.capstone.rag.devtools;

/** The embedding provider, model and vector size the project is configured for. */
public record EmbeddingModelInfo(String provider, String model, int dimensions) {}
