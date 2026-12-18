package com.capstone.rag.devtools;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.error.ExternalServiceException;
import com.capstone.rag.error.FieldIssue;
import com.capstone.rag.error.ValidationException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/** Local debugging queries over the vector store. Never logs the query or chunk content. */
@Service
public class DevToolsService {

  private static final Logger log = LoggerFactory.getLogger(DevToolsService.class);
  private static final String PROVIDER = "google-genai";

  private final VectorStore vectorStore;
  private final RagProperties properties;

  public DevToolsService(VectorStore vectorStore, RagProperties properties) {
    this.vectorStore = vectorStore;
    this.properties = properties;
  }

  public EmbeddingModelInfo embeddingModelInfo() {
    RagProperties.Embedding embedding = properties.embedding();
    return new EmbeddingModelInfo(PROVIDER, embedding.model(), embedding.dimensions());
  }

  public List<VectorMatch> search(String query, Integer topK) {
    int maxQueryLength = properties.devtools().maxQueryLength();
    int maxTopK = properties.devtools().maxTopK();
    int k = topK == null ? properties.retrieval().topK() : topK;

    String stripped = query == null ? "" : query.strip();
    List<FieldIssue> issues = new ArrayList<>();
    if (stripped.isEmpty()) {
      issues.add(new FieldIssue("query", "must not be blank"));
    } else if (stripped.codePointCount(0, stripped.length()) > maxQueryLength) {
      issues.add(new FieldIssue("query", "must be at most " + maxQueryLength + " characters"));
    }
    if (k < 1 || k > maxTopK) {
      issues.add(new FieldIssue("topK", "must be between 1 and " + maxTopK));
    }
    if (!issues.isEmpty()) {
      throw new ValidationException("The request is invalid.", issues);
    }

    long started = System.nanoTime();
    int queryLength = stripped.codePointCount(0, stripped.length());
    List<Document> documents;
    try {
      documents =
          vectorStore.similaritySearch(
              SearchRequest.builder().query(stripped).topK(k).similarityThreshold(0.0).build());
    } catch (DataAccessException e) {
      log.atError()
          .addKeyValue("queryLength", queryLength)
          .addKeyValue("exception", e.getClass().getSimpleName())
          .log("Vector search failed");
      throw e;
    } catch (RuntimeException e) {
      log.atError()
          .addKeyValue("queryLength", queryLength)
          .addKeyValue("exception", e.getClass().getSimpleName())
          .log("Vector search failed");
      throw new ExternalServiceException("Embedding or vector search failed", e);
    }

    List<VectorMatch> matches =
        documents.stream()
            .map(DevToolsService::toMatch)
            .sorted(Comparator.comparingDouble(VectorMatch::similarity).reversed())
            .toList();
    log.atInfo()
        .addKeyValue("queryLength", queryLength)
        .addKeyValue("topK", k)
        .addKeyValue("resultCount", matches.size())
        .addKeyValue("latencyMs", (System.nanoTime() - started) / 1_000_000)
        .log("Vector search completed");
    return matches;
  }

  private static VectorMatch toMatch(Document document) {
    Map<String, Object> metadata = document.getMetadata();
    Object documentId = metadata.get("documentId");
    Double score = document.getScore();
    return new VectorMatch(
        document.getId(),
        documentId == null ? null : documentId.toString(),
        toInteger(metadata.get("chunkIndex")),
        score == null ? 0.0 : score,
        document.getText());
  }

  private static Integer toInteger(Object value) {
    if (value instanceof Number number) {
      return number.intValue();
    }
    if (value instanceof String text) {
      try {
        return Integer.valueOf(text.strip());
      } catch (NumberFormatException e) {
        return null;
      }
    }
    return null;
  }
}
