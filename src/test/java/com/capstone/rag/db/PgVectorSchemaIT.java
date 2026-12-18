package com.capstone.rag.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.JsonPath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
class PgVectorSchemaIT {

  @Container
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(
          DockerImageName.parse("ankane/pgvector").asCompatibleSubstituteFor("postgres"));

  @BeforeAll
  static void migrate() {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .placeholders(Map.of("embedding_dimensions", "768"))
        .load()
        .migrate();
  }

  private static Connection connect() throws SQLException {
    return java.sql.DriverManager.getConnection(
        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  private static String vectorLiteral(int size) {
    return IntStream.range(0, size)
        .mapToObj(i -> i == 0 ? "1.0" : "0.0")
        .collect(Collectors.joining(",", "[", "]"));
  }

  @Test
  void migrationCreatesTableAndStatsReportOneRow() throws Exception {
    try (Connection c = connect()) {
      try (PreparedStatement ps =
          c.prepareStatement(
              "INSERT INTO document_chunks (id, content, metadata, embedding)"
                  + " VALUES (?::uuid, ?, ?::jsonb, ?::vector)")) {
        ps.setString(1, java.util.UUID.randomUUID().toString());
        ps.setString(2, "hello");
        ps.setString(3, "{\"documentId\":\"doc-1\"}");
        ps.setString(4, vectorLiteral(768));
        ps.executeUpdate();
      }
      String sql = Files.readString(Path.of("scripts/tools/sql/table-stats.sql"));
      try (Statement st = c.createStatement();
          ResultSet rs = st.executeQuery(sql)) {
        assertThat(rs.next()).isTrue();
        String json = rs.getString(1);
        assertThat(JsonPath.<Integer>read(json, "$.rowCount")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(json, "$.documentCount")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(json, "$.embeddingDimensions")).isEqualTo(768);
        assertThat(JsonPath.<List<String>>read(json, "$.indexes"))
            .contains("idx_document_chunks_embedding", "idx_document_chunks_document_id");
        assertThat(JsonPath.<String>read(json, "$.extensionVersion")).isNotNull();
        assertThat(rs.next()).isFalse();
      }
    }
  }

  @Test
  void rejectsAVectorOfTheWrongDimension() throws Exception {
    try (Connection c = connect();
        PreparedStatement ps =
            c.prepareStatement(
                "INSERT INTO document_chunks (id, content, embedding)"
                    + " VALUES (?::uuid, 'x', ?::vector)")) {
      ps.setString(1, java.util.UUID.randomUUID().toString());
      ps.setString(2, "[1,2,3]");
      assertThatThrownBy(ps::executeUpdate)
          .isInstanceOf(SQLException.class)
          .hasMessageContaining("expected 768 dimensions");
    }
  }

  @Test
  void rollbackScriptDropsTheTable() throws Exception {
    // Runs last in effect: it destroys the table, so use a fresh database for isolation.
    try (Connection admin = connect();
        Statement st = admin.createStatement()) {
      st.execute("CREATE DATABASE rollback_check");
    }
    String url = POSTGRES.getJdbcUrl().replaceAll("/[^/?]+(\\?|$)", "/rollback_check$1");
    Flyway.configure()
        .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .placeholders(Map.of("embedding_dimensions", "768"))
        .load()
        .migrate();
    String rollback =
        Files.readString(Path.of("src/main/resources/db/rollback/U1__drop_document_chunks.sql"));
    try (Connection c =
            java.sql.DriverManager.getConnection(
                url, POSTGRES.getUsername(), POSTGRES.getPassword());
        Statement st = c.createStatement()) {
      st.execute(rollback);
      try (ResultSet rs = st.executeQuery("SELECT to_regclass('document_chunks')")) {
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString(1)).isNull();
      }
    }
  }
}
