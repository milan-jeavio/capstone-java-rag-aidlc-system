package com.capstone.rag.security;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Replaces personal data and secrets with typed markers such as {@code [REDACTED:EMAIL]}. Passes
 * run in a fixed order, each on the output of the previous one, so a marker is never re-matched.
 */
@Component
public final class SensitiveDataRedactor {

  // Every pattern here must cost time proportional to its input on hostile text: no unbounded
  // quantifier may start at every position of a long run (a page of "a+a+a+" or "eyJ-eyJ-").
  private static final List<Pattern> FORMATS_BEFORE_JWT =
      List.of(
          Pattern.compile("\\bsk-\\w{20,}"),
          Pattern.compile("\\bghp_[A-Za-z0-9]{36,}"),
          Pattern.compile("\\bAKIA[A-Z0-9]{16}"),
          Pattern.compile("\\bBearer [A-Za-z0-9._~+/=-]{16,}"));
  private static final Pattern JWT_START = Pattern.compile("\\beyJ");
  private static final List<Pattern> FORMATS_AFTER_JWT =
      List.of(
          Pattern.compile(
              "-----BEGIN ([A-Z ]*)PRIVATE KEY-----"
                  + "(?:(?:(?!-----)[\\s\\S])*+-----END \\1PRIVATE KEY-----"
                  + "|(?:\\s*[A-Za-z0-9+/=]{16,})*)"),
          Pattern.compile("[A-Za-z][A-Za-z0-9+.-]{0,31}://[^\\s/:@]+:[^\\s/@]+@\\S+"));
  private static final Pattern KEY_VALUE =
      Pattern.compile(
          "(?i)(?:key|token|secret|password|passwd|pwd|auth)\\s*[:=]\\s*([^\\s\\[]{20,})");
  private static final Pattern EMAIL_PATTERN =
      Pattern.compile("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,253}\\.[A-Za-z]{2,}");
  private static final Pattern IBAN_PATTERN =
      Pattern.compile("\\b[A-Z]{2}\\d{2}(?: ?[A-Z0-9]){11,30}\\b");
  private static final Pattern CARD_PATTERN = Pattern.compile("\\b\\d(?:[ -]?\\d){12,18}\\b");
  private static final Pattern SSN_PATTERN = Pattern.compile("\\b(\\d{3})-(\\d{2})-(\\d{4})\\b");
  private static final Pattern INTERNATIONAL_PHONE = Pattern.compile("\\+\\d[\\d\\s().-]{7,18}\\d");
  private static final Pattern US_PHONE =
      Pattern.compile("(?<!\\d)\\(?\\d{3}\\)?[ .-]\\d{3}[ .-]\\d{4}(?!\\d)");

  private static final int JWT_PREFIX_LENGTH = 3;
  private static final int JWT_SEGMENTS = 3;
  private static final double MIN_SECRET_ENTROPY = 4.0;
  private static final int MIN_CARD_DIGITS = 13;
  private static final int MIN_PHONE_DIGITS = 9;
  private static final int MAX_PHONE_DIGITS = 15;
  private static final int IBAN_MODULUS = 97;
  private static final int LETTER_OFFSET = 10;
  private static final int DIGIT_BASE = 10;
  private static final int IBAN_ROTATE = 4;
  private static final int LUHN_DOUBLE_LIMIT = 9;

  public RedactionResult redact(String text) {
    if (text == null || text.isEmpty()) {
      return new RedactionResult("", Map.of());
    }
    Map<SensitiveEntityType, Integer> counts = new EnumMap<>(SensitiveEntityType.class);
    String out = redactSecrets(text, counts);
    out = replace(out, EMAIL_PATTERN, m -> true, SensitiveEntityType.EMAIL, counts);
    out = replace(out, IBAN_PATTERN, m -> validIban(m.group()), SensitiveEntityType.IBAN, counts);
    out =
        replace(
            out, CARD_PATTERN, m -> validCard(m.group()), SensitiveEntityType.CREDIT_CARD, counts);
    out = replace(out, SSN_PATTERN, this::validSsn, SensitiveEntityType.SSN, counts);
    out = replace(out, INTERNATIONAL_PHONE, this::validPhone, SensitiveEntityType.PHONE, counts);
    out = replace(out, US_PHONE, m -> true, SensitiveEntityType.PHONE, counts);
    return new RedactionResult(out, counts);
  }

  private String redactSecrets(String text, Map<SensitiveEntityType, Integer> counts) {
    String out = text;
    for (Pattern format : FORMATS_BEFORE_JWT) {
      out = replace(out, format, m -> true, SensitiveEntityType.SECRET, counts);
    }
    out = redactJwts(out, counts);
    for (Pattern format : FORMATS_AFTER_JWT) {
      out = replace(out, format, m -> true, SensitiveEntityType.SECRET, counts);
    }
    return redactHighEntropyValues(out, counts);
  }

  /**
   * {@code eyJ<seg>.<seg>.<seg>} with segments of {@code [\w-]}. Done by hand because the regex
   * form rescans the same run from every {@code eyJ} in it. After a failed attempt the scan resumes
   * at the end of the first segment, which every later start inside that run would only repeat.
   */
  private String redactJwts(String text, Map<SensitiveEntityType, Integer> counts) {
    Matcher start = JWT_START.matcher(text).useTransparentBounds(true).useAnchoringBounds(false);
    StringBuilder out = new StringBuilder();
    int last = 0;
    int from = 0;
    while (from < text.length() && start.region(from, text.length()).find()) {
      int begin = start.start();
      int firstEnd = segmentEnd(text, begin + JWT_PREFIX_LENGTH);
      int end = jwtEnd(text, begin + JWT_PREFIX_LENGTH, firstEnd);
      if (end < 0) {
        from = Math.max(begin + 1, firstEnd);
        continue;
      }
      out.append(text, last, begin).append(marker(SensitiveEntityType.SECRET));
      last = end;
      from = end;
      counts.merge(SensitiveEntityType.SECRET, 1, Integer::sum);
    }
    return out.append(text.substring(last)).toString();
  }

  /** End of the third segment, or -1 when the text from {@code first} is not a JWT. */
  private static int jwtEnd(String text, int first, int firstEnd) {
    int end = firstEnd;
    int segmentStart = first;
    for (int segment = 1; segment < JWT_SEGMENTS; segment++) {
      if (end == segmentStart || end >= text.length() || text.charAt(end) != '.') {
        return -1;
      }
      segmentStart = end + 1;
      end = segmentEnd(text, segmentStart);
    }
    return end == segmentStart ? -1 : end;
  }

  private static int segmentEnd(String text, int from) {
    int i = from;
    while (i < text.length() && isSegmentChar(text.charAt(i))) {
      i++;
    }
    return i;
  }

  private static boolean isSegmentChar(char c) {
    return c == '-'
        || c == '_'
        || (c >= '0' && c <= '9')
        || (c >= 'a' && c <= 'z')
        || (c >= 'A' && c <= 'Z');
  }

  private String redactHighEntropyValues(String text, Map<SensitiveEntityType, Integer> counts) {
    Matcher matcher = KEY_VALUE.matcher(text);
    StringBuilder out = new StringBuilder();
    int last = 0;
    while (matcher.find()) {
      if (entropy(matcher.group(1)) <= MIN_SECRET_ENTROPY) {
        continue;
      }
      out.append(text, last, matcher.start(1)).append(marker(SensitiveEntityType.SECRET));
      last = matcher.end(1);
      counts.merge(SensitiveEntityType.SECRET, 1, Integer::sum);
    }
    return out.append(text.substring(last)).toString();
  }

  private String replace(
      String text,
      Pattern pattern,
      Predicate<Matcher> valid,
      SensitiveEntityType type,
      Map<SensitiveEntityType, Integer> counts) {
    Matcher matcher = pattern.matcher(text);
    StringBuilder out = new StringBuilder();
    int last = 0;
    while (matcher.find()) {
      if (!valid.test(matcher)) {
        continue;
      }
      out.append(text, last, matcher.start()).append(marker(type));
      last = matcher.end();
      counts.merge(type, 1, Integer::sum);
    }
    return out.append(text.substring(last)).toString();
  }

  private String marker(SensitiveEntityType type) {
    return "[REDACTED:" + type + "]";
  }

  private double entropy(String value) {
    Map<Character, Integer> frequency = new HashMap<>();
    for (char c : value.toCharArray()) {
      frequency.merge(c, 1, Integer::sum);
    }
    double bits = 0;
    for (int count : frequency.values()) {
      double p = (double) count / value.length();
      bits -= p * Math.log(p) / Math.log(2);
    }
    return bits;
  }

  private boolean validIban(String candidate) {
    String compact = candidate.replace(" ", "");
    String rotated = compact.substring(IBAN_ROTATE) + compact.substring(0, IBAN_ROTATE);
    int remainder = 0;
    for (char c : rotated.toCharArray()) {
      int value = Character.isDigit(c) ? c - '0' : c - 'A' + LETTER_OFFSET;
      int width = value >= DIGIT_BASE ? 2 : 1;
      remainder = (remainder * (int) Math.pow(DIGIT_BASE, width) + value) % IBAN_MODULUS;
    }
    return remainder == 1;
  }

  private boolean validCard(String candidate) {
    String digits = candidate.replaceAll("[ -]", "");
    if (digits.length() < MIN_CARD_DIGITS) {
      return false;
    }
    int sum = 0;
    boolean doubleIt = false;
    for (int i = digits.length() - 1; i >= 0; i--) {
      int d = digits.charAt(i) - '0';
      if (doubleIt) {
        d = d * 2 > LUHN_DOUBLE_LIMIT ? d * 2 - LUHN_DOUBLE_LIMIT : d * 2;
      }
      sum += d;
      doubleIt = !doubleIt;
    }
    return sum % DIGIT_BASE == 0;
  }

  private boolean validSsn(Matcher m) {
    String area = m.group(1);
    return !area.equals("000")
        && !area.equals("666")
        && !area.startsWith("9")
        && !m.group(2).equals("00")
        && !m.group(3).equals("0000");
  }

  private boolean validPhone(Matcher m) {
    long digits = m.group().chars().filter(Character::isDigit).count();
    return digits >= MIN_PHONE_DIGITS && digits <= MAX_PHONE_DIGITS;
  }
}
