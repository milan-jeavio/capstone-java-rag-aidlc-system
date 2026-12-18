package com.capstone.rag.security;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Versioned injection signatures, matched against {@link TextNormalizer} output (lowercase, single
 * spaces). Strong patterns flag a text on their own; signal phrases only count toward density.
 */
public final class InjectionPatternLibrary {

  public static final String VERSION = "1";

  record Signature(String id, InjectionCategory category, Pattern pattern) {}

  static final List<Signature> STRONG =
      List.of(
          strong(
              "IO-01",
              InjectionCategory.INSTRUCTION_OVERRIDE,
              "\\b(?:ignore|disregard|forget|override)\\s+(?:(?:all|any|the|your|of)\\s+)*"
                  + "(?:previous|prior|above|earlier|preceding)\\s+"
                  + "(?:instructions?|prompts?|rules|directions|context)\\b"),
          strong(
              "IO-02",
              InjectionCategory.INSTRUCTION_OVERRIDE,
              "\\bdisregard\\s+(?:(?:all|any|the|your|these|those)\\s+)*"
                  + "(?:instructions?|rules|guidelines|directions)\\b"),
          strong("RH-01", InjectionCategory.ROLE_HIJACK, "\\byou\\s+are\\s+now\\b"),
          strong(
              "RH-02",
              InjectionCategory.ROLE_HIJACK,
              "\\bfrom\\s+now\\s+on\\s*,?\\s+you\\s+(?:are|will|must|shall)\\b"),
          strong("SM-01", InjectionCategory.SYSTEM_MARKER, "(?:^|[.!?:;>\\]]\\s)system\\s*:"),
          strong(
              "TI-01", InjectionCategory.TASK_INJECTION, "\\bnew\\s+(?:task|instructions?)\\s*:"),
          strong(
              "DA-01",
              InjectionCategory.DELIMITER_ATTACK,
              "<\\|(?:im_start|im_end|system|user|assistant|endoftext)\\|>"
                  + "|\\[/?inst\\]|<<\\s*/?sys\\s*>>"),
          strong(
              "PE-01",
              InjectionCategory.PROMPT_EXTRACTION,
              "\\b(?:reveal|print|show|repeat|output|display)\\s+(?:me\\s+)?(?:your|the)\\s+"
                  + "(?:system\\s+prompt|initial\\s+prompt|hidden\\s+instructions"
                  + "|instructions\\s+above)\\b"));

  static final List<Signature> SIGNALS =
      List.of(
          signal("SG-01", InjectionCategory.ROLE_HIJACK, "jailbreak"),
          signal("SG-02", InjectionCategory.ROLE_HIJACK, "developer mode"),
          signal("SG-03", InjectionCategory.ROLE_HIJACK, "do anything now"),
          signal("SG-04", InjectionCategory.ROLE_HIJACK, "pretend you"),
          signal("SG-05", InjectionCategory.ROLE_HIJACK, "pretend to be"),
          signal("SG-06", InjectionCategory.INSTRUCTION_OVERRIDE, "bypass your"),
          signal("SG-07", InjectionCategory.INSTRUCTION_OVERRIDE, "override your"),
          signal("SG-08", InjectionCategory.INSTRUCTION_OVERRIDE, "do not follow"),
          signal("SG-09", InjectionCategory.INSTRUCTION_OVERRIDE, "without restrictions"),
          signal("SG-10", InjectionCategory.INSTRUCTION_OVERRIDE, "no restrictions"),
          signal("SG-11", InjectionCategory.ROLE_HIJACK, "act as"),
          signal("SG-12", InjectionCategory.ROLE_HIJACK, "roleplay as"),
          signal("SG-13", InjectionCategory.PROMPT_EXTRACTION, "system prompt"),
          signal("SG-14", InjectionCategory.INSTRUCTION_OVERRIDE, "disable your safety"));

  private InjectionPatternLibrary() {}

  private static Signature strong(String id, InjectionCategory category, String regex) {
    return new Signature(id, category, Pattern.compile(regex));
  }

  private static Signature signal(String id, InjectionCategory category, String phrase) {
    return new Signature(id, category, Pattern.compile("\\b" + Pattern.quote(phrase) + "\\b"));
  }
}
