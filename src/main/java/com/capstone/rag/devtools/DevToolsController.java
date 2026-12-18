package com.capstone.rag.devtools;

import com.capstone.rag.web.ApiResponse;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Local-only debugging endpoints. Exists only under the {@code local} profile. */
@RestController
@Profile("local")
@RequestMapping("/internal/dev")
public class DevToolsController {

  private final DevToolsService service;

  public DevToolsController(DevToolsService service) {
    this.service = service;
  }

  @GetMapping("/embedding-model")
  public ApiResponse<EmbeddingModelInfo> embeddingModel() {
    return ApiResponse.of(service.embeddingModelInfo());
  }

  @GetMapping("/vectors")
  public ApiResponse<List<VectorMatch>> vectors(
      @RequestParam(required = false) String query, @RequestParam(required = false) Integer topK) {
    return ApiResponse.of(service.search(query, topK));
  }
}
