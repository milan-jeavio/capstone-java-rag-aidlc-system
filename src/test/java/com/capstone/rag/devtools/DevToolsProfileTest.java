package com.capstone.rag.devtools;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.error.GlobalExceptionHandler;
import com.capstone.rag.web.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Without the local profile no devtools route exists. */
@WebMvcTest(DevToolsController.class)
@Import({DevToolsService.class, GlobalExceptionHandler.class, RequestIdFilter.class})
@EnableConfigurationProperties(RagProperties.class)
class DevToolsProfileTest {

  @Autowired MockMvc mvc;
  @MockitoBean VectorStore vectorStore;

  @Test
  void embeddingModelRouteIsAbsentWithoutLocalProfile() throws Exception {
    mvc.perform(get("/internal/dev/embedding-model"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
  }

  @Test
  void vectorsRouteIsAbsentWithoutLocalProfile() throws Exception {
    mvc.perform(get("/internal/dev/vectors").param("query", "q"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
  }
}
