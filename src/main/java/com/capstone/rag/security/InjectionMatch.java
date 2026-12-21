package com.capstone.rag.security;

/** One signature hit. It holds the pattern ID and size only, never the matched text. */
public record InjectionMatch(
    String patternId, InjectionCategory category, boolean isStrong, int tokenCount) {}
