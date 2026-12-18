package com.capstone.rag.ingestion;

import java.util.List;

/** Access tags carried by every chunk (RAG-04). */
public record AccessTags(String tenantId, String sensitivityLabel, List<String> allowedRoles) {

  public AccessTags {
    allowedRoles = allowedRoles == null ? List.of() : List.copyOf(allowedRoles);
  }
}
