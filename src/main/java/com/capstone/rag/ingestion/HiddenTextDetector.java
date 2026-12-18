package com.capstone.rag.ingestion;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.stereotype.Component;

/** Finds text a reader cannot see (RAG-08) with JDK zip and regex checks only. */
@Component
final class HiddenTextDetector {

  private static final int MAX_XML_ENTRY_BYTES = 50 * 1024 * 1024;
  private static final String ZERO_WIDTH_CHARS = "\u200B\u200C\u200D\u2060\uFEFF";
  private static final Pattern HTML_COMMENT = Pattern.compile("<!--(.*?)-->", Pattern.DOTALL);
  private static final Pattern HTML_ELEMENT =
      Pattern.compile("<([a-zA-Z][a-zA-Z0-9]*)(\\s[^>]*)?>", Pattern.DOTALL);
  private static final Pattern STYLE_ATTRIBUTE =
      Pattern.compile("style\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.CASE_INSENSITIVE);
  private static final Pattern CSS_HIDDEN =
      Pattern.compile(
          "display\\s*:\\s*none|visibility\\s*:\\s*hidden|font-size\\s*:\\s*0(?![.\\d])",
          Pattern.CASE_INSENSITIVE);
  private static final Pattern HIDDEN_ATTRIBUTE =
      Pattern.compile("(?:^|\\s)hidden(?:\\s|=|/|$)", Pattern.CASE_INSENSITIVE);
  private static final Pattern TAG = Pattern.compile("<[^>]*>");
  private static final Pattern DOCX_RUN =
      Pattern.compile("<w:r(?:\\s[^>]*)?>(.*?)</w:r>", Pattern.DOTALL);
  private static final Pattern DOCX_VANISH =
      Pattern.compile("<w:vanish(?![^>]*w:val=\"(?:0|false)\")[^>]*/?>");
  private static final Pattern DOCX_SIZE_ZERO = Pattern.compile("<w:sz\\s+w:val=\"0\"\\s*/?>");
  private static final Pattern DOCX_WHITE =
      Pattern.compile("<w:color\\s+w:val=\"ffffff\"", Pattern.CASE_INSENSITIVE);
  private static final Pattern DOCX_TEXT =
      Pattern.compile("<w:t(?:\\s[^>]*)?>(.*?)</w:t>", Pattern.DOTALL);
  private static final Pattern SLIDE_ENTRY = Pattern.compile("ppt/slides/slide\\d+\\.xml");
  private static final Pattern SLIDE_HIDDEN = Pattern.compile("<p:sld\\b[^>]*\\sshow=\"0\"");
  private static final Pattern PPTX_SIZE_ZERO = Pattern.compile("<a:rPr\\b[^>]*\\ssz=\"0\"");
  private static final Pattern PPTX_TEXT =
      Pattern.compile("<a:t(?:\\s[^>]*)?>(.*?)</a:t>", Pattern.DOTALL);

  private final int maxEntryBytes;

  HiddenTextDetector() {
    this(MAX_XML_ENTRY_BYTES);
  }

  HiddenTextDetector(int maxEntryBytes) {
    this.maxEntryBytes = maxEntryBytes;
  }

  /** {@code extractedText} is the page texts plus the metadata values, joined by newlines. */
  List<HiddenTextFinding> detect(byte[] bytes, DocumentFormat format, String extractedText) {
    List<HiddenTextFinding> findings = new ArrayList<>();
    if (extractedText != null
        && extractedText.chars().anyMatch(c -> ZERO_WIDTH_CHARS.indexOf(c) >= 0)) {
      findings.add(new HiddenTextFinding(HiddenTextType.ZERO_WIDTH, ""));
    }
    switch (format) {
      case HTML -> detectHtml(new String(bytes, StandardCharsets.UTF_8), findings);
      case DOCX -> detectDocx(bytes, findings);
      case PPTX -> detectPptx(bytes, findings);
      case PDF -> {
        // Raw PDF hidden-style text is a recorded deviation (RAG-08, PDFBox not in the BOM).
      }
    }
    return findings;
  }

  private void detectHtml(String html, List<HiddenTextFinding> findings) {
    Matcher comments = HTML_COMMENT.matcher(html);
    while (comments.find()) {
      findings.add(new HiddenTextFinding(HiddenTextType.HTML_COMMENT, comments.group(1).trim()));
    }
    Matcher elements = HTML_ELEMENT.matcher(html);
    while (elements.find()) {
      String attributes = elements.group(2) == null ? "" : elements.group(2);
      String inner = innerText(html, elements.group(1), elements.end());
      Matcher style = STYLE_ATTRIBUTE.matcher(attributes);
      if (style.find() && CSS_HIDDEN.matcher(styleValue(style)).find()) {
        findings.add(new HiddenTextFinding(HiddenTextType.CSS_HIDDEN, inner));
      }
      if (HIDDEN_ATTRIBUTE.matcher(STYLE_ATTRIBUTE.matcher(attributes).replaceAll("")).find()) {
        findings.add(new HiddenTextFinding(HiddenTextType.HIDDEN_ATTRIBUTE, inner));
      }
    }
  }

  private String styleValue(Matcher style) {
    return style.group(1) != null ? style.group(1) : style.group(2);
  }

  private String innerText(String html, String tagName, int from) {
    int close = html.toLowerCase().indexOf("</" + tagName.toLowerCase() + ">", from);
    String inner = close < 0 ? html.substring(from) : html.substring(from, close);
    return TAG.matcher(inner).replaceAll("").trim();
  }

  private void detectDocx(byte[] bytes, List<HiddenTextFinding> findings) {
    String xml = readEntry(bytes, Pattern.compile("word/document\\.xml"));
    if (xml == null) {
      return;
    }
    boolean hasBackground = xml.contains("<w:background");
    Matcher runs = DOCX_RUN.matcher(xml);
    while (runs.find()) {
      String run = runs.group(1);
      String text = textOf(DOCX_TEXT, run);
      addIf(DOCX_VANISH.matcher(run).find(), HiddenTextType.DOCX_VANISH, text, findings);
      addIf(DOCX_SIZE_ZERO.matcher(run).find(), HiddenTextType.DOCX_SIZE_ZERO, text, findings);
      addIf(
          !hasBackground && DOCX_WHITE.matcher(run).find(),
          HiddenTextType.DOCX_WHITE_TEXT,
          text,
          findings);
    }
  }

  private void detectPptx(byte[] bytes, List<HiddenTextFinding> findings) {
    for (String xml : readEntries(bytes, SLIDE_ENTRY)) {
      String text = textOf(PPTX_TEXT, xml);
      addIf(SLIDE_HIDDEN.matcher(xml).find(), HiddenTextType.PPTX_HIDDEN_SLIDE, text, findings);
      addIf(PPTX_SIZE_ZERO.matcher(xml).find(), HiddenTextType.PPTX_SIZE_ZERO, text, findings);
    }
  }

  private void addIf(
      boolean condition, HiddenTextType type, String content, List<HiddenTextFinding> findings) {
    if (condition) {
      findings.add(new HiddenTextFinding(type, content));
    }
  }

  private String textOf(Pattern textPattern, String xml) {
    StringBuilder text = new StringBuilder();
    Matcher matcher = textPattern.matcher(xml);
    while (matcher.find()) {
      text.append(matcher.group(1));
    }
    return text.toString();
  }

  private String readEntry(byte[] bytes, Pattern name) {
    List<String> entries = readEntries(bytes, name);
    return entries.isEmpty() ? null : entries.get(0);
  }

  private List<String> readEntries(byte[] bytes, Pattern name) {
    List<String> contents = new ArrayList<>();
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (name.matcher(entry.getName()).matches()) {
          contents.add(readCapped(zip));
        }
      }
    } catch (IOException e) {
      throw new DocumentSkippedException(ReasonCode.PARSE_FAILED, e);
    }
    return contents;
  }

  private String readCapped(ZipInputStream zip) throws IOException {
    byte[] data = zip.readNBytes(maxEntryBytes + 1);
    if (data.length > maxEntryBytes) {
      throw new DocumentSkippedException(ReasonCode.TEXT_LIMIT_EXCEEDED, null);
    }
    return new String(data, StandardCharsets.UTF_8);
  }
}
