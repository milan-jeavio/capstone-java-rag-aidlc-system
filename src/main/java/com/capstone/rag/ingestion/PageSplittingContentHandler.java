package com.capstone.rag.ingestion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Receives Tika's XHTML events and keeps one text per PDF page or PPTX slide, plus the metadata
 * values (title and meta contents). Stops the parse once the extracted text passes the cap.
 */
final class PageSplittingContentHandler extends DefaultHandler {

  private static final String DIV = "div";
  private static final String CLASS = "class";
  private static final String PAGE_CLASS = "page";
  private static final String SLIDE_CLASS = "slide-content";
  private static final String TITLE = "title";
  private static final String META = "meta";
  private static final String CONTENT = "content";
  private static final Set<String> SKIPPED = Set.of("head", "script", "style");
  private static final Set<String> LINE_ENDS =
      Set.of("p", DIV, "li", "tr", "br", "h1", "h2", "h3", "h4", "h5", "h6");

  /** Thrown when the extracted text is longer than the configured cap. */
  static final class TextLimitExceededException extends SAXException {
    TextLimitExceededException() {
      super("extracted text limit exceeded");
    }
  }

  private final int maxCharacters;
  private final List<StringBuilder> pages = new ArrayList<>();
  private final StringBuilder unpaged = new StringBuilder();
  private final List<String> metaValues = new ArrayList<>();
  private final Deque<String> open = new ArrayDeque<>();
  private final StringBuilder title = new StringBuilder();
  private StringBuilder current = unpaged;
  private int skipDepth;
  private int total;

  PageSplittingContentHandler(int maxCharacters) {
    this.maxCharacters = maxCharacters;
  }

  List<String> pages() {
    if (pages.isEmpty()) {
      return List.of(unpaged.toString());
    }
    return pages.stream().map(StringBuilder::toString).toList();
  }

  List<String> metaValues() {
    return List.copyOf(metaValues);
  }

  @Override
  public void startElement(String uri, String localName, String qName, Attributes attributes)
      throws SAXException {
    String name = localName == null || localName.isEmpty() ? qName : localName;
    open.push(name);
    if (SKIPPED.contains(name)) {
      skipDepth++;
    }
    if (META.equals(name) && attributes.getValue(CONTENT) != null) {
      metaValues.add(attributes.getValue(CONTENT));
    }
    if (DIV.equals(name) && startsPage(attributes.getValue(CLASS))) {
      current = new StringBuilder();
      pages.add(current);
    }
  }

  private boolean startsPage(String cssClass) {
    return PAGE_CLASS.equals(cssClass) || SLIDE_CLASS.equals(cssClass);
  }

  @Override
  public void endElement(String uri, String localName, String qName) throws SAXException {
    String name = open.isEmpty() ? "" : open.pop();
    if (TITLE.equals(name)) {
      metaValues.add(title.toString().trim());
      title.setLength(0);
      return;
    }
    if (SKIPPED.contains(name)) {
      skipDepth--;
      return;
    }
    if (LINE_ENDS.contains(name)) {
      append("\n");
    }
  }

  @Override
  public void characters(char[] ch, int start, int length) throws SAXException {
    String text = new String(ch, start, length);
    if (TITLE.equals(open.peek())) {
      title.append(text);
      return;
    }
    if (skipDepth == 0) {
      append(text);
    }
  }

  @Override
  public void ignorableWhitespace(char[] ch, int start, int length) throws SAXException {
    characters(ch, start, length);
  }

  private void append(String text) throws SAXException {
    total += text.length();
    if (total > maxCharacters) {
      throw new TextLimitExceededException();
    }
    current.append(text);
  }

  @Override
  public String toString() {
    return String.join("\n", pages());
  }
}
