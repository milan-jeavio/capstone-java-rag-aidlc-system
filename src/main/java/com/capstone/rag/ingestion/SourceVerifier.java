package com.capstone.rag.ingestion;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

/**
 * Source checks before a file is read for parsing: connector origin (RAG-02), checksum (RAG-03).
 */
final class SourceVerifier {

  private static final String FILESYSTEM = "filesystem";
  private static final String UNKNOWN = "unknown";

  private SourceVerifier() {}

  static String originOf(Resource file) {
    if (file instanceof FileSystemResource) {
      return FILESYSTEM;
    }
    try {
      return "file".equals(file.getURL().getProtocol()) ? FILESYSTEM : UNKNOWN;
    } catch (IOException | RuntimeException e) {
      return UNKNOWN;
    }
  }

  static void verify(
      Resource file, String expectedOrigin, String expectedSha256, long maxFileBytes) {
    if (!originOf(file).equals(expectedOrigin)) {
      throw new DocumentSkippedException(ReasonCode.SOURCE_MISMATCH, null);
    }
    if (expectedSha256 == null) {
      return;
    }
    String actual = sha256(FileBytes.read(file, maxFileBytes));
    if (!actual.equalsIgnoreCase(expectedSha256.trim())) {
      throw new DocumentSkippedException(ReasonCode.CHECKSUM_MISMATCH, null);
    }
  }

  private static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
