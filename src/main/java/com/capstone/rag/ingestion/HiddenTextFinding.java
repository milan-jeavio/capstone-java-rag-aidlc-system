package com.capstone.rag.ingestion;

/** One piece of hidden text. {@code toString} shows the type only, never the content. */
public record HiddenTextFinding(HiddenTextType type, String content) {

  @Override
  public String toString() {
    return "HiddenTextFinding[" + type + "]";
  }
}
