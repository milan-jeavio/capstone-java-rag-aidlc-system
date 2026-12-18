package com.capstone.rag.ingestion;

/** Kinds of hidden text found in a file (RAG-08). */
public enum HiddenTextType {
  ZERO_WIDTH,
  HTML_COMMENT,
  CSS_HIDDEN,
  HIDDEN_ATTRIBUTE,
  DOCX_VANISH,
  DOCX_SIZE_ZERO,
  DOCX_WHITE_TEXT,
  PPTX_HIDDEN_SLIDE,
  PPTX_SIZE_ZERO
}
