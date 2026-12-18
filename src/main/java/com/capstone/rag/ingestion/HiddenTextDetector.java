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
  private static final Pattern STYLE_ATTRIBUTE =
      Pattern.compile("style\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", Pattern.CASE_INSENSITIVE);
  private static final Pattern CSS_HIDDEN =
      Pattern.compile(
          "display\\s*:\\s*none|visibility\\s*:\\s*hidden|font-size\\s*:\\s*0(?![.\\d])",
          Pattern.CASE_INSENSITIVE);
  private static final Pattern HIDDEN_ATTRIBUTE =
      Pattern.compile("(?:^|\\s)hidden(?:\\s|=|/|$)", Pattern.CASE_INSENSITIVE);
  private static final Pattern DOCX_SIZE_ZERO = Pattern.compile("\\s+w:val=\"0\"\\s*/?");
  private static final Pattern DOCX_WHITE =
      Pattern.compile("\\s+w:val=\"ffffff\"", Pattern.CASE_INSENSITIVE);
  private static final Pattern SLIDE_ENTRY = Pattern.compile("ppt/slides/slide\\d+\\.xml");
  private static final Pattern SLIDE_HIDDEN = Pattern.compile("\\sshow=\"0\"");
  private static final Pattern PPTX_SIZE_ZERO = Pattern.compile("\\ssz=\"0\"");

  /**
   * One opening tag. Tags are found with {@code indexOf} and never with a pattern that runs to a
   * closing character, so a page full of unclosed tags costs one pass, not one pass per tag.
   */
  private record Tag(String name, String attributes, int end) {}

  private final long maxTotalBytes;

  /**
   * The decompressed XML read from one file, and the text spans scanned in one HTML page, may not
   * pass {@code max-extracted-characters}.
   */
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
    int start = html.indexOf("<!--");
    while (start >= 0) {
      int end = html.indexOf("-->", start + 4);
      String body = end < 0 ? html.substring(start + 4) : html.substring(start + 4, end);
      findings.add(new HiddenTextFinding(HiddenTextType.HTML_COMMENT, body.trim()));
      if (end < 0) {
        break; // an unclosed comment hides the rest of the page, as in a browser
      }
      start = html.indexOf("<!--", end + 3);
    }
    String lower = html.toLowerCase(Locale.ROOT);
    long scanned = 0;
    int pos = 0;
    for (Tag tag = nextTag(html, pos); tag != null; tag = nextTag(html, pos)) {
      pos = tag.end();
      Matcher style = STYLE_ATTRIBUTE.matcher(tag.attributes());
      boolean cssHidden = style.find() && CSS_HIDDEN.matcher(styleValue(style)).find();
      boolean attributeHidden =
          HIDDEN_ATTRIBUTE.matcher(STYLE_ATTRIBUTE.matcher(tag.attributes()).replaceAll("")).find();
      if (!cssHidden && !attributeHidden) {
        continue;
      }
      int close = lower.indexOf("</" + tag.name().toLowerCase(Locale.ROOT) + ">", pos);
      int stop = close < 0 ? html.length() : Math.min(close, html.length());
      scanned += stop - pos;
      if (scanned > maxTotalBytes) {
        throw new DocumentSkippedException(ReasonCode.TEXT_LIMIT_EXCEEDED, null);
      }
      String inner = stripTags(html.substring(pos, stop)).trim();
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

  /** Removes {@code <...>} spans; a {@code <} with no later {@code >} stays as text. */
  private static String stripTags(String text) {
    StringBuilder out = new StringBuilder(text.length());
    int i = 0;
    while (true) {
      int open = text.indexOf('<', i);
      int close = open < 0 ? -1 : text.indexOf('>', open + 1);
      if (close < 0) {
        return out.append(text, i, text.length()).toString();
      }
      out.append(text, i, open);
      i = close + 1;
    }
  }

  /** The next complete opening tag at or after {@code from}, or null when none is left. */
  private static Tag nextTag(String text, int from) {
    int open = text.indexOf('<', from);
    while (open >= 0) {
      int nameEnd = open + 1;
      if (nameEnd < text.length() && Character.isLetter(text.charAt(nameEnd))) {
        while (nameEnd < text.length() && isNameChar(text.charAt(nameEnd))) {
          nameEnd++;
        }
        char after = nameEnd < text.length() ? text.charAt(nameEnd) : 0;
        if (after == '>' || after == '/' || Character.isWhitespace(after)) {
          int close = text.indexOf('>', nameEnd);
          if (close < 0) {
            return null; // nothing after this can be closed either
          }
          return new Tag(
              text.substring(open + 1, nameEnd), text.substring(nameEnd, close), close + 1);
        }
      }
      open = text.indexOf('<', open + 1);
    }
    return null;
  }

  private static boolean isNameChar(char c) {
    return Character.isLetterOrDigit(c) || c == ':' || c == '_' || c == '-' || c == '.';
  }

  /**
   * Bodies of the {@code <tagName>} elements, in order. An element with no closing tag ends the
   * walk: no later one can close either.
   */
  private static List<String> bodies(String xml, String tagName) {
    String close = "</" + tagName + ">";
    List<String> bodies = new ArrayList<>();
    int pos = 0;
    for (Tag tag = nextTag(xml, pos); tag != null; tag = nextTag(xml, pos)) {
      pos = tag.end();
      if (!tag.name().equals(tagName) || tag.attributes().endsWith("/")) {
        continue;
      }
      int end = xml.indexOf(close, pos);
      if (end < 0) {
        break;
      }
      bodies.add(xml.substring(pos, end));
      pos = end + close.length();
    }
    return bodies;
  }

  private static String textOf(String xml, String textTag) {
    return String.join("", bodies(xml, textTag));
  }

  private void detectDocx(byte[] bytes, List<HiddenTextFinding> findings) {
    forEachEntry(
        bytes,
        Pattern.compile("word/document\\.xml"),
        xml -> {
          boolean hasBackground = xml.contains("<w:background");
          for (String run : bodies(xml, "w:r")) {
            boolean vanish = false;
            boolean sizeZero = false;
            boolean white = false;
            int pos = 0;
            for (Tag tag = nextTag(run, pos); tag != null; tag = nextTag(run, pos)) {
              pos = tag.end();
              switch (tag.name()) {
                case "w:vanish" ->
                    vanish |=
                        !tag.attributes().contains("w:val=\"0\"")
                            && !tag.attributes().contains("w:val=\"false\"");
                case "w:sz" -> sizeZero |= DOCX_SIZE_ZERO.matcher(tag.attributes()).matches();
                case "w:color" -> white |= DOCX_WHITE.matcher(tag.attributes()).lookingAt();
                default -> {}
              }
            }
            String text = textOf(run, "w:t");
            addIf(vanish, HiddenTextType.DOCX_VANISH, text, findings);
            addIf(sizeZero, HiddenTextType.DOCX_SIZE_ZERO, text, findings);
            addIf(!hasBackground && white, HiddenTextType.DOCX_WHITE_TEXT, text, findings);
          }
        });
  }

  private void detectPptx(byte[] bytes, List<HiddenTextFinding> findings) {
    forEachEntry(
        bytes,
        SLIDE_ENTRY,
        xml -> {
          boolean hidden = false;
          boolean sizeZero = false;
          int pos = 0;
          for (Tag tag = nextTag(xml, pos); tag != null; tag = nextTag(xml, pos)) {
            pos = tag.end();
            switch (tag.name()) {
              case "p:sld" -> hidden |= SLIDE_HIDDEN.matcher(tag.attributes()).find();
              case "a:rPr" -> sizeZero |= PPTX_SIZE_ZERO.matcher(tag.attributes()).find();
              default -> {}
            }
          }
          String text = textOf(xml, "a:t");
          addIf(hidden, HiddenTextType.PPTX_HIDDEN_SLIDE, text, findings);
          addIf(sizeZero, HiddenTextType.PPTX_SIZE_ZERO, text, findings);
        });
  }

  private void addIf(
      boolean condition, HiddenTextType type, String content, List<HiddenTextFinding> findings) {
    if (condition) {
      findings.add(new HiddenTextFinding(type, content));
    }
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
