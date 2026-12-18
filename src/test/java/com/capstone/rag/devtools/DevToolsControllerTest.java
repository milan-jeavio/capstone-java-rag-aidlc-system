package com.capstone.rag.devtools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.capstone.rag.config.RagProperties;
import com.capstone.rag.error.GlobalExceptionHandler;
import com.capstone.rag.web.RequestIdFilter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(DevToolsController.class)
@ActiveProfiles("local")
@Import({
  DevToolsService.class,
  GlobalExceptionHandler.class,
  RequestIdFilter.class,
  LocalHostOnlyConfig.class
})
@EnableConfigurationProperties(RagProperties.class)
@ExtendWith(OutputCaptureExtension.class)
class DevToolsControllerTest {

  @Autowired MockMvc mvc;
  @MockitoBean VectorStore vectorStore;

  @Test
  void embeddingModelReturnsConfiguredValues() throws Exception {
    MvcResult result =
        mvc.perform(get("/internal/dev/embedding-model"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.provider").value("google-genai"))
            .andExpect(jsonPath("$.data.model").value("gemini-embedding-001"))
            .andExpect(jsonPath("$.data.dimensions").value(768))
            .andReturn();
    String header = result.getResponse().getHeader("X-Request-Id");
    assertThat(result.getResponse().getContentAsString())
        .contains("\"requestId\":\"" + header + "\"");
    verifyNoInteractions(vectorStore);
  }

  @Test
  void vectorsReturnSortedMatchesWithFields() throws Exception {
    Document low = Document.builder().id("c-low").text("low text").score(0.42).build();
    Document high =
        Document.builder()
            .id("c-high")
            .text("high text")
            .metadata(Map.of("documentId", "doc-1", "chunkIndex", 3))
            .score(0.83)
            .build();
    when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(low, high));

    mvc.perform(get("/internal/dev/vectors").param("query", "what is x"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].similarity").value(0.83))
        .andExpect(jsonPath("$.data[0].chunkId").value("c-high"))
        .andExpect(jsonPath("$.data[0].documentId").value("doc-1"))
        .andExpect(jsonPath("$.data[0].chunkIndex").value(3))
        .andExpect(jsonPath("$.data[0].content").value("high text"))
        .andExpect(jsonPath("$.data[1].similarity").value(0.42))
        .andExpect(jsonPath("$.data[1].documentId").doesNotExist())
        .andExpect(jsonPath("$.data[1].chunkIndex").doesNotExist());

    ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
    verify(vectorStore).similaritySearch(captor.capture());
    assertThat(captor.getValue().getTopK()).isEqualTo(5);
    assertThat(captor.getValue().getSimilarityThreshold()).isEqualTo(0.0);
  }

  @Test
  void documentWithNoScoreIsReportedWithZeroSimilarity() throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class)))
        .thenReturn(List.of(Document.builder().id("c1").text("t").build()));

    mvc.perform(get("/internal/dev/vectors").param("query", "q"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].similarity").value(0.0));
  }

  @Test
  void emptyStoreReturns200WithEmptyData() throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

    mvc.perform(get("/internal/dev/vectors").param("query", "q"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data").isEmpty());
  }

  static List<String[]> badQueries() {
    return List.of(
        new String[] {null},
        new String[] {""},
        new String[] {"   "},
        new String[] {"a".repeat(1001)},
        new String[] {"\uD83D\uDE42".repeat(1001)});
  }

  @ParameterizedTest
  @MethodSource("badQueries")
  void queryOutOfBoundsReturns400WithoutSearching(String query) throws Exception {
    var request = get("/internal/dev/vectors");
    if (query != null) {
      request = request.param("query", query);
    }
    mvc.perform(request)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.error.details[0].field").value("query"));
    verifyNoInteractions(vectorStore);
  }

  @ParameterizedTest
  @MethodSource("goodQueries")
  void queryAtTheLimitIsAccepted(String query) throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
    mvc.perform(get("/internal/dev/vectors").param("query", query)).andExpect(status().isOk());
  }

  static List<String[]> goodQueries() {
    return List.of(new String[] {"a".repeat(1000)}, new String[] {"\uD83D\uDE42".repeat(1000)});
  }

  @ParameterizedTest
  @MethodSource("badTopK")
  void topKOutOfBoundsReturns400WithoutSearching(String topK) throws Exception {
    mvc.perform(get("/internal/dev/vectors").param("query", "q").param("topK", topK))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.details[0].field").value("topK"));
    verifyNoInteractions(vectorStore);
  }

  static List<String[]> badTopK() {
    return List.of(
        new String[] {"0"}, new String[] {"21"}, new String[] {"-1"}, new String[] {"abc"});
  }

  @Test
  void topKAtTheUpperBoundIsPassedToTheStore() throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

    mvc.perform(get("/internal/dev/vectors").param("query", "q").param("topK", "20"))
        .andExpect(status().isOk());

    ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
    verify(vectorStore).similaritySearch(captor.capture());
    assertThat(captor.getValue().getTopK()).isEqualTo(20);
  }

  @Test
  void queryIsTrimmedBeforeTheLengthCheckAndBeforeSearching() throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

    mvc.perform(get("/internal/dev/vectors").param("query", "  " + "a".repeat(1000) + "  "))
        .andExpect(status().isOk());

    ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
    verify(vectorStore).similaritySearch(captor.capture());
    assertThat(captor.getValue().getQuery()).isEqualTo("a".repeat(1000));
  }

  @Test
  void emptyTopKParameterFallsBackToTheDefault() throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

    mvc.perform(get("/internal/dev/vectors").param("query", "q").param("topK", ""))
        .andExpect(status().isOk());

    ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
    verify(vectorStore).similaritySearch(captor.capture());
    assertThat(captor.getValue().getTopK()).isEqualTo(5);
  }

  @Test
  void invalidQueryAndTopKReportBothIssues() throws Exception {
    mvc.perform(get("/internal/dev/vectors").param("query", " ").param("topK", "0"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.details.length()").value(2));
  }

  @Test
  void storeFailureMapsToBadGatewayWithoutCauseText() throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class)))
        .thenThrow(new RuntimeException("boom-detail"));

    MvcResult result =
        mvc.perform(get("/internal/dev/vectors").param("query", "q"))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.error.code").value("EXTERNAL_SERVICE_ERROR"))
            .andReturn();
    assertThat(result.getResponse().getContentAsString()).doesNotContain("boom-detail");
  }

  @Test
  void databaseFailureMapsToInternalError() throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class)))
        .thenThrow(new DataAccessResourceFailureException("db down"));

    mvc.perform(get("/internal/dev/vectors").param("query", "q"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"evil.example.com", "evil.example.com:8080", "127.0.0.1.evil.com", "10.0.0.5"})
  void foreignHostHeaderIsRejectedWith404WithoutSearching(String host) throws Exception {
    mvc.perform(get("/internal/dev/vectors").param("query", "q").header("Host", host))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    mvc.perform(get("/internal/dev/embedding-model").header("Host", host))
        .andExpect(status().isNotFound());
    verifyNoInteractions(vectorStore);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"127.0.0.1", "127.0.0.1:8080", "localhost", "localhost:9090", "LOCALHOST"})
  void loopbackHostHeaderIsAccepted(String host) throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
    mvc.perform(get("/internal/dev/vectors").param("query", "q").header("Host", host))
        .andExpect(status().isOk());
  }

  @Test
  void logsNeverContainQueryOrContent(CapturedOutput output) throws Exception {
    when(vectorStore.similaritySearch(any(SearchRequest.class)))
        .thenReturn(
            List.of(Document.builder().id("c1").text("needle-chunk-content").score(0.5).build()));
    mvc.perform(get("/internal/dev/vectors").param("query", "needle-question-text"))
        .andExpect(status().isOk());
    String afterSuccess = output.getAll();
    assertThat(afterSuccess)
        .doesNotContain("needle-question-text")
        .doesNotContain("needle-chunk-content")
        .contains("queryLength")
        .contains("topK")
        .contains("resultCount");

    when(vectorStore.similaritySearch(any(SearchRequest.class)))
        .thenThrow(new RuntimeException("store failed"));
    mvc.perform(get("/internal/dev/vectors").param("query", "needle-question-text"))
        .andExpect(status().isBadGateway());
    assertThat(output.getAll())
        .doesNotContain("needle-question-text")
        .doesNotContain("needle-chunk-content");
  }
}
