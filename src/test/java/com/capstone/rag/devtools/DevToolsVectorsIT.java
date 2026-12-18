package com.capstone.rag.devtools;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(
    properties = {
      "spring.ai.model.chat=none",
      "spring.ai.model.embedding=none",
      // The connection auto-configuration still wants a key to exist; Gemini is never called.
      "spring.ai.google.genai.api-key=not-a-real-key",
      "spring.ai.google.genai.embedding.api-key=not-a-real-key"
    })
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Testcontainers
class DevToolsVectorsIT {

  @Container
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse("ankane/pgvector").asCompatibleSubstituteFor("postgres"));

  @DynamicPropertySource
  static void datasource(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  static float[] fixedVector() {
    float[] vector = new float[768];
    vector[0] = 1.0f;
    return vector;
  }

  @TestConfiguration
  static class StubEmbeddingConfig {
    @Bean
    @Primary
    EmbeddingModel stubEmbeddingModel() {
      return new EmbeddingModel() {
        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
          var embeddings =
              java.util.stream.IntStream.range(0, request.getInstructions().size())
                  .mapToObj(i -> new Embedding(fixedVector(), i))
                  .toList();
          return new EmbeddingResponse(embeddings);
        }

        @Override
        public float[] embed(org.springframework.ai.document.Document document) {
          return fixedVector();
        }

        @Override
        public int dimensions() {
          return 768;
        }
      };
    }
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  @Test
  void vectorsEndpointReturnsTheStoredChunkWithSimilarityNearOne() throws Exception {
    UUID id = UUID.randomUUID();
    String literal =
        "["
            + java.util.stream.IntStream.range(0, 768)
                .mapToObj(i -> i == 0 ? "1.0" : "0.0")
                .collect(Collectors.joining(","))
            + "]";
    jdbc.update(
        "INSERT INTO document_chunks (id, content, metadata, embedding)"
            + " VALUES (?, ?, ?::jsonb, ?::vector)",
        id,
        "stored chunk",
        "{\"documentId\":\"doc-1\",\"chunkIndex\":0}",
        literal);

    mvc.perform(get("/internal/dev/vectors").param("query", "anything"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].chunkId").value(id.toString()))
        .andExpect(jsonPath("$.data[0].documentId").value("doc-1"))
        .andExpect(jsonPath("$.data[0].chunkIndex").value(0))
        .andExpect(
            jsonPath("$.data[0].similarity").value(org.hamcrest.Matchers.closeTo(1.0, 0.001)));
  }
}
