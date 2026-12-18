package com.capstone.rag.ingestion;

import java.util.List;

/** Raw parser output: one text per page or slide, and the metadata values. */
record ParsedContent(List<String> pages, List<String> metaValues) {}
