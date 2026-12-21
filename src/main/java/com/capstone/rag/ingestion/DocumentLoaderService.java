package com.capstone.rag.ingestion;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.error.DocumentQuarantinedException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.ExtractedTextFormatter;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

/**
 * Parses a PDF, DOCX, PPTX or HTML file into one screened, redacted {@link Document} per page or
 * slide. Nothing from the file is ever logged.
 */
@Service
public class DocumentLoaderService {

  private final RagProperties properties;
  private final DocumentScreener screener;

  public DocumentLoaderService(RagProperties properties, DocumentScreener screener) {
    this.properties = properties;
    this.screener = screener;
  }

  public List<Document> load(Resource file, String documentId) {
    return loadWithReport(file, documentId).pages();
  }

  public LoadedDocument loadWithReport(Resource file, String documentId) {
    byte[] bytes = FileBytes.read(file, properties.ingestion().maxFileSize().toBytes());
    String name = file.getFilename();
    DocumentFormat format = DocumentFormat.detect(name, bytes);
    String hash = sha256(bytes);
    ParsedContent parsed = parse(bytes, name);
    if (parsed.pages().stream().allMatch(String::isBlank)) {
      throw new DocumentSkippedException(ReasonCode.EMPTY, null);
    }
    ScreenedDocument screened = screenOrQuarantine(parsed, bytes, format, hash);
    List<Document> pages = buildPages(screened, documentId, name, hash, format);
    if (pages.isEmpty()) {
      throw new DocumentSkippedException(ReasonCode.EMPTY, null);
    }
    return new LoadedDocument(pages, hash, screened.report());
  }

  private ScreenedDocument screenOrQuarantine(
      ParsedContent parsed, byte[] bytes, DocumentFormat format, String hash) {
    try {
      return screener.screen(parsed, bytes, format);
    } catch (DocumentQuarantinedException ex) {
      throw ex.withContentHash(hash);
    }
  }

  private ParsedContent parse(byte[] bytes, String name) {
    PageSplittingContentHandler handler =
        new PageSplittingContentHandler(properties.ingestion().maxExtractedCharacters());
    Resource resource =
        new ByteArrayResource(bytes) {
          @Override
          public String getFilename() {
            return name;
          }
        };
    try {
      new TikaDocumentReader(resource, handler, ExtractedTextFormatter.defaults()).get();
    } catch (RuntimeException e) {
      throw new DocumentSkippedException(reasonFor(e), e);
    }
    return new ParsedContent(handler.pages(), handler.metaValues());
  }

  private ReasonCode reasonFor(Throwable failure) {
    for (Throwable t = failure; t != null; t = t.getCause()) {
      if (t instanceof PageSplittingContentHandler.TextLimitExceededException) {
        return ReasonCode.TEXT_LIMIT_EXCEEDED;
      }
    }
    return ReasonCode.PARSE_FAILED;
  }

  private List<Document> buildPages(
      ScreenedDocument screened,
      String documentId,
      String name,
      String hash,
      DocumentFormat format) {
    boolean numbered = format == DocumentFormat.PDF || format == DocumentFormat.PPTX;
    List<Document> pages = new ArrayList<>();
    for (int i = 0; i < screened.pageTexts().size(); i++) {
      String text = screened.pageTexts().get(i);
      if (text.isBlank()) {
        continue;
      }
      Map<String, Object> metadata = new LinkedHashMap<>();
      metadata.put("documentId", documentId);
      metadata.put("documentName", name);
      metadata.put("contentHash", hash);
      if (numbered) {
        metadata.put("page", i + 1);
      }
      pages.add(Document.builder().text(text).metadata(metadata).build());
    }
    return pages;
  }

  private String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
