package com.capstone.rag.error;

import java.util.List;

/** The {@code error} object of the org error envelope. */
public record ErrorBody(String code, String message, List<FieldIssue> details) {}
