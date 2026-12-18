package com.capstone.rag.devtools;

/** One stored chunk returned by a debug similarity search. Field order is the JSON order. */
public record VectorMatch(
    String chunkId, String documentId, Integer chunkIndex, double similarity, String content) {}
