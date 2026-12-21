package com.capstone.rag.security;

/** Kinds of personal data and secrets that are redacted before chunking (DATA-13, DATA-25). */
public enum SensitiveEntityType {
  EMAIL,
  PHONE,
  SSN,
  CREDIT_CARD,
  IBAN,
  SECRET
}
