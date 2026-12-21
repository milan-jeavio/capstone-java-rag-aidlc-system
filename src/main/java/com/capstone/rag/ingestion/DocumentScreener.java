package com.capstone.rag.ingestion;

import com.capstone.rag.error.DocumentQuarantinedException;
import com.capstone.rag.security.InjectionCategory;
import com.capstone.rag.security.InjectionMatch;
import com.capstone.rag.security.InjectionPatternLibrary;
import com.capstone.rag.security.InjectionScanResult;
import com.capstone.rag.security.InjectionScanner;
import com.capstone.rag.security.RedactionResult;
import com.capstone.rag.security.SensitiveDataRedactor;
import com.capstone.rag.security.SensitiveEntityType;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Screens a parsed file in a fixed order: hidden text, clean, scan, then redact. Text that
 * injection screening flags quarantines the whole document before anything is redacted.
 */
@Component
final class DocumentScreener {

  private final InjectionScanner scanner;
  private final SensitiveDataRedactor redactor;
  private final HiddenTextDetector detector;

  DocumentScreener(
      InjectionScanner scanner, SensitiveDataRedactor redactor, HiddenTextDetector detector) {
    this.scanner = scanner;
    this.redactor = redactor;
    this.detector = detector;
  }

  ScreenedDocument screen(ParsedContent parsed, byte[] bytes, DocumentFormat format) {
    List<String> all = new ArrayList<>(parsed.pages());
    all.addAll(parsed.metaValues());
    List<HiddenTextFinding> findings = detector.detect(bytes, format, String.join("\n", all));
    List<String> pages = parsed.pages().stream().map(DocumentScreener::clean).toList();

    Set<ReasonCode> reasons = new LinkedHashSet<>();
    Map<InjectionCategory, Integer> textMatches = new EnumMap<>(InjectionCategory.class);
    Map<InjectionCategory, Integer> metaMatches = new EnumMap<>(InjectionCategory.class);
    for (String page : pages) {
      scanInto(page, ReasonCode.INJECTION_TEXT, textMatches, reasons);
    }
    for (String meta : parsed.metaValues()) {
      scanInto(clean(meta), ReasonCode.INJECTION_METADATA, metaMatches, reasons);
    }
    for (HiddenTextFinding finding : findings) {
      scanInto(clean(finding.content()), ReasonCode.INJECTION_TEXT, textMatches, reasons);
    }
    if (!findings.isEmpty()) {
      reasons.add(ReasonCode.HIDDEN_TEXT);
    }
    Set<HiddenTextType> hiddenTypes = EnumSet.noneOf(HiddenTextType.class);
    findings.forEach(f -> hiddenTypes.add(f.type()));
    if (!reasons.isEmpty()) {
      ScreeningReport report = report(hiddenTypes, textMatches, metaMatches, Map.of());
      throw new DocumentQuarantinedException(List.copyOf(reasons), report, null);
    }
    return redact(pages, hiddenTypes, textMatches, metaMatches);
  }

  private ScreenedDocument redact(
      List<String> pages,
      Set<HiddenTextType> hiddenTypes,
      Map<InjectionCategory, Integer> textMatches,
      Map<InjectionCategory, Integer> metaMatches) {
    Map<SensitiveEntityType, Integer> redactions = new EnumMap<>(SensitiveEntityType.class);
    List<String> redacted = new ArrayList<>();
    for (String page : pages) {
      RedactionResult result = redactor.redact(page);
      result.countsByType().forEach((type, count) -> redactions.merge(type, count, Integer::sum));
      redacted.add(result.text());
    }
    return new ScreenedDocument(
        redacted, report(hiddenTypes, textMatches, metaMatches, redactions));
  }

  private void scanInto(
      String text,
      ReasonCode strongReason,
      Map<InjectionCategory, Integer> counts,
      Set<ReasonCode> reasons) {
    if (text.isBlank()) {
      return;
    }
    InjectionScanResult result = scanner.scan(text);
    for (InjectionMatch match : result.matches()) {
      counts.merge(match.category(), 1, Integer::sum);
    }
    if (result.hasStrongMatch()) {
      reasons.add(strongReason);
    }
  }

  private ScreeningReport report(
      Set<HiddenTextType> hiddenTypes,
      Map<InjectionCategory, Integer> textMatches,
      Map<InjectionCategory, Integer> metaMatches,
      Map<SensitiveEntityType, Integer> redactions) {
    return new ScreeningReport(
        hiddenTypes, textMatches, metaMatches, redactions, InjectionPatternLibrary.VERSION);
  }

  /** NFC; drops nulls, control characters except newline and tab, and invisible code points. */
  static String clean(String text) {
    if (text == null) {
      return "";
    }
    StringBuilder out = new StringBuilder(text.length());
    Normalizer.normalize(text, Normalizer.Form.NFC)
        .codePoints()
        .forEach(cp -> {
          int type = Character.getType(cp);
          boolean keptControl = cp == '\n' || cp == '\t';
          if (type == Character.FORMAT || (type == Character.CONTROL && !keptControl)) {
            return;
          }
          out.appendCodePoint(cp);
        });
    return out.toString();
  }
}
