package com.capstone.rag.support;

import org.springframework.ai.content.MediaContent;
import org.springframework.ai.tokenizer.TokenCountEstimator;

/** Counts whitespace-separated words as tokens, so tests can do exact token arithmetic. */
public final class WordCountEstimator implements TokenCountEstimator {

  @Override
  public int estimate(String text) {
    if (text == null || text.isBlank()) {
      return 0;
    }
    return text.trim().split("\\s+").length;
  }

  @Override
  public int estimate(MediaContent content) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int estimate(Iterable<MediaContent> contents) {
    throw new UnsupportedOperationException();
  }
}
