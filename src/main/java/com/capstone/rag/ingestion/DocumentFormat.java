package com.capstone.rag.ingestion;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The supported file formats, detected from the extension and confirmed by the content. */
public enum DocumentFormat {
  PDF,
  DOCX,
  PPTX,
  HTML;

  private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
  private static final byte[] ZIP_MAGIC = {'P', 'K', 3, 4};
  private static final String CONTENT_TYPES = "[Content_Types].xml";
  private static final int MAX_CONTENT_TYPES_BYTES = 1024 * 1024;
  private static final int HTML_SNIFF_BYTES = 1024;

  public static DocumentFormat detect(String fileName, byte[] bytes) {
    String extension = extensionOf(fileName);
    boolean matches =
        switch (extension) {
          case "pdf" -> startsWith(bytes, PDF_MAGIC);
          case "docx" -> isOffice(bytes, "wordprocessingml");
          case "pptx" -> isOffice(bytes, "presentationml");
          case "html", "htm" -> isText(bytes);
          default -> false;
        };
    if (!matches) {
      throw new DocumentSkippedException(ReasonCode.UNSUPPORTED_TYPE, null);
    }
    return switch (extension) {
      case "pdf" -> PDF;
      case "docx" -> DOCX;
      case "pptx" -> PPTX;
      default -> HTML;
    };
  }

  private static String extensionOf(String fileName) {
    if (fileName == null || fileName.lastIndexOf('.') < 0) {
      return "";
    }
    return fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
  }

  private static boolean startsWith(byte[] bytes, byte[] prefix) {
    if (bytes.length < prefix.length) {
      return false;
    }
    for (int i = 0; i < prefix.length; i++) {
      if (bytes[i] != prefix[i]) {
        return false;
      }
    }
    return true;
  }

  private static boolean isText(byte[] bytes) {
    if (bytes.length == 0) {
      return false;
    }
    for (int i = 0; i < Math.min(bytes.length, HTML_SNIFF_BYTES); i++) {
      if (bytes[i] == 0) {
        return false;
      }
    }
    return true;
  }

  private static boolean isOffice(byte[] bytes, String marker) {
    if (!startsWith(bytes, ZIP_MAGIC)) {
      return false;
    }
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (CONTENT_TYPES.equals(entry.getName())) {
          byte[] head = zip.readNBytes(MAX_CONTENT_TYPES_BYTES);
          return new String(head, StandardCharsets.UTF_8).contains(marker);
        }
      }
      return false;
    } catch (IOException e) {
      return false;
    }
  }
}
