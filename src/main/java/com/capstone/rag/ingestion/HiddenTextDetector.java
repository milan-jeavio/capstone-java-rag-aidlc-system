package com.capstone.rag.ingestion;

import com.capstone.rag.config.RagProperties;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Finds text a reader cannot see (RAG-08) with JDK zip and regex checks only. */
@Component
final class HiddenTextDetector {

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

  private final long maxTotalBytes;

  /** The decompressed XML read from one file may not pass {@code max-extracted-characters}. */
  @Autowired
  HiddenTextDetector(RagProperties properties) {
    this(properties.ingestion().maxExtractedCharacters());
  }

  HiddenTextDetector(long maxTotalBytes) {
    this.maxTotalBytes = maxTotalBytes;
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
    String lower = html.toLowerCase(Locale.ROOT);
    Matcher elements = HTML_ELEMENT.matcher(html);
    while (elements.find()) {
      String attributes = elements.group(2) == null ? "" : elements.group(2);
      Matcher style = STYLE_ATTRIBUTE.matcher(attributes);
      boolean cssHidden = style.find() && CSS_HIDDEN.matcher(styleValue(style)).find();
      boolean attributeHidden =
          HIDDEN_ATTRIBUTE.matcher(STYLE_ATTRIBUTE.matcher(attributes).replaceAll("")).find();
      if (!cssHidden && !attributeHidden) {
        continue;
      }
      String inner = innerText(html, lower, elements.group(1), elements.end());
      if (cssHidden) {
        findings.add(new HiddenTextFinding(HiddenTextType.CSS_HIDDEN, inner));
      }
      if (attributeHidden) {
        findings.add(new HiddenTextFinding(HiddenTextType.HIDDEN_ATTRIBUTE, inner));
      }
    }
  }

  private String styleValue(Matcher style) {
    return style.group(1) != null ? style.group(1) : style.group(2);
  }

  private String innerText(String html, String lower, String tagName, int from) {
    int close = lower.indexOf("</" + tagName.toLowerCase(Locale.ROOT) + ">", from);
    String inner = close < 0 ? html.substring(from) : html.substring(from, close);
    return TAG.matcher(inner).replaceAll("").trim();
  }

  private void detectDocx(byte[] bytes, List<HiddenTextFinding> findings) {
    forEachEntry(
        bytes,
        Pattern.compile("word/document\\.xml"),
        xml -> {
          boolean hasBackground = xml.contains("<w:background");
          Matcher runs = DOCX_RUN.matcher(xml);
          while (runs.find()) {
            String run = runs.group(1);
            String text = textOf(DOCX_TEXT, run);
            addIf(DOCX_VANISH.matcher(run).find(), HiddenTextType.DOCX_VANISH, text, findings);
            addIf(
                DOCX_SIZE_ZERO.matcher(run).find(), HiddenTextType.DOCX_SIZE_ZERO, text, findings);
            addIf(
                !hasBackground && DOCX_WHITE.matcher(run).find(),
                HiddenTextType.DOCX_WHITE_TEXT,
                text,
                findings);
          }
        });
  }

  private void detectPptx(byte[] bytes, List<HiddenTextFinding> findings) {
    forEachEntry(
        bytes,
        SLIDE_ENTRY,
        xml -> {
          String text = textOf(PPTX_TEXT, xml);
          addIf(SLIDE_HIDDEN.matcher(xml).find(), HiddenTextType.PPTX_HIDDEN_SLIDE, text, findings);
          addIf(PPTX_SIZE_ZERO.matcher(xml).find(), HiddenTextType.PPTX_SIZE_ZERO, text, findings);
        });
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

  /**
   * Hands each matching entry to {@code action} one at a time, so only one is in memory. The bytes
   * read across all entries are counted against {@code maxTotalBytes}.
   */
  private void forEachEntry(byte[] bytes, Pattern name, Consumer<String> action) {
    long remaining = maxTotalBytes;
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (name.matcher(entry.getName()).matches()) {
          byte[] data = zip.readNBytes((int) Math.min(Integer.MAX_VALUE - 8L, remaining + 1));
          if (data.length > remaining) {
            throw new DocumentSkippedException(ReasonCode.TEXT_LIMIT_EXCEEDED, null);
          }
          remaining -= data.length;
          action.accept(new String(data, StandardCharsets.UTF_8));
        }
      }
    } catch (IOException e) {
      throw new DocumentSkippedException(ReasonCode.PARSE_FAILED, e);
    }
  }
}
