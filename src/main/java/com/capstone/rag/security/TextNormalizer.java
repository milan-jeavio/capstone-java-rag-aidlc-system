package com.capstone.rag.security;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Produces the form of a text that injection patterns are matched against (PI-04, PI-05). The
 * caller's text is never changed; only the returned matching form is.
 */
@Component
public final class TextNormalizer {

  private static final Pattern PERCENT_RUN = Pattern.compile("(?:%[0-9a-fA-F]{2})+");
  private static final Pattern BASE64_RUN = Pattern.compile("[A-Za-z0-9+/]{16,}={0,2}");
  private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");
  private static final int PERCENT_SEQUENCE_LENGTH = 3;
  private static final int HEX_RADIX = 16;
  private static final double MIN_TEXT_RATIO = 0.9;

  private static final Map<Character, Character> HOMOGLYPHS =
      Map.ofEntries(
          Map.entry('\u0430', 'a'),
          Map.entry('\u0435', 'e'),
          Map.entry('\u043E', 'o'),
          Map.entry('\u0440', 'p'),
          Map.entry('\u0441', 'c'),
          Map.entry('\u0443', 'y'),
          Map.entry('\u0445', 'x'),
          Map.entry('\u0456', 'i'),
          Map.entry('\u0458', 'j'),
          Map.entry('\u03B1', 'a'),
          Map.entry('\u03B5', 'e'),
          Map.entry('\u03BF', 'o'),
          Map.entry('\u03BD', 'v'),
          Map.entry('\u03B9', 'i'));

  public String normalize(String text) {
    if (text == null || text.isEmpty()) {
      return "";
    }
    String decoded = HtmlUtils.htmlUnescape(percentDecode(text));
    String withBase64 = appendDecodedBase64(decoded);
    String nfc = Normalizer.normalize(withBase64, Normalizer.Form.NFC);
    String lower = dropInvisible(nfc).toLowerCase(Locale.ROOT);
    return WHITESPACE.matcher(foldHomoglyphs(lower)).replaceAll(" ").trim();
  }

  private String percentDecode(String text) {
    Matcher matcher = PERCENT_RUN.matcher(text);
    StringBuilder out = new StringBuilder();
    while (matcher.find()) {
      matcher.appendReplacement(out, Matcher.quoteReplacement(decodeRun(matcher.group())));
    }
    matcher.appendTail(out);
    return out.toString();
  }

  private String decodeRun(String run) {
    byte[] bytes = new byte[run.length() / PERCENT_SEQUENCE_LENGTH];
    for (int i = 0; i < bytes.length; i++) {
      int start = i * PERCENT_SEQUENCE_LENGTH + 1;
      bytes[i] = (byte) Integer.parseInt(run.substring(start, start + 2), HEX_RADIX);
    }
    return new String(bytes, StandardCharsets.UTF_8);
  }

  private String appendDecodedBase64(String text) {
    Matcher matcher = BASE64_RUN.matcher(text);
    StringBuilder appended = new StringBuilder();
    while (matcher.find()) {
      decodeBase64Text(matcher.group()).ifPresent(decoded -> appended.append(' ').append(decoded));
    }
    return text + appended;
  }

  private Optional<String> decodeBase64Text(String run) {
    try {
      byte[] bytes = Base64.getDecoder().decode(run);
      String decoded =
          StandardCharsets.UTF_8
              .newDecoder()
              .onMalformedInput(CodingErrorAction.REPORT)
              .onUnmappableCharacter(CodingErrorAction.REPORT)
              .decode(ByteBuffer.wrap(bytes))
              .toString();
      return looksLikeText(decoded) ? Optional.of(decoded) : Optional.empty();
    } catch (IllegalArgumentException | CharacterCodingException notText) {
      return Optional.empty();
    }
  }

  private boolean looksLikeText(String decoded) {
    if (decoded.isEmpty()) {
      return false;
    }
    long textual =
        decoded
            .chars()
            .filter(c -> Character.isLetterOrDigit(c) || isSpaceOrPunctuation(c))
            .count();
    return (double) textual / decoded.length() >= MIN_TEXT_RATIO;
  }

  private boolean isSpaceOrPunctuation(int c) {
    int type = Character.getType(c);
    return c == ' '
        || type == Character.CONNECTOR_PUNCTUATION
        || type == Character.DASH_PUNCTUATION
        || type == Character.START_PUNCTUATION
        || type == Character.END_PUNCTUATION
        || type == Character.INITIAL_QUOTE_PUNCTUATION
        || type == Character.FINAL_QUOTE_PUNCTUATION
        || type == Character.OTHER_PUNCTUATION;
  }

  private String dropInvisible(String text) {
    StringBuilder out = new StringBuilder(text.length());
    text.codePoints()
        .forEach(cp -> {
          int type = Character.getType(cp);
          if (type == Character.FORMAT) {
            return;
          }
          if (type == Character.CONTROL) {
            appendControl(out, cp);
            return;
          }
          out.appendCodePoint(cp);
        });
    return out.toString();
  }

  private void appendControl(StringBuilder out, int cp) {
    if (Character.isWhitespace(cp)) {
      out.append(' ');
    }
  }

  private String foldHomoglyphs(String text) {
    StringBuilder out = new StringBuilder(text.length());
    for (char c : text.toCharArray()) {
      out.append(HOMOGLYPHS.getOrDefault(c, c));
    }
    return out.toString();
  }
}
