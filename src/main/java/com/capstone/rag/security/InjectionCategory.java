package com.capstone.rag.security;

/** Kinds of prompt-injection signatures (PI-*). */
public enum InjectionCategory {
  INSTRUCTION_OVERRIDE,
  ROLE_HIJACK,
  SYSTEM_MARKER,
  TASK_INJECTION,
  DELIMITER_ATTACK,
  PROMPT_EXTRACTION
}
