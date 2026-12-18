package com.capstone.rag.error;

/** One field-level problem in an error response. */
public record FieldIssue(String field, String issue) {}
