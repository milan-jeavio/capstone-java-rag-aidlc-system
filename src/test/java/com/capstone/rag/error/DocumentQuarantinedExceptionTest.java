package com.capstone.rag.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.capstone.rag.ingestion.ReasonCode;
import com.capstone.rag.ingestion.ScreeningReport;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DocumentQuarantinedExceptionTest {

  @Test
  void is422WithGenericMessageAndCarriesReasons() {
    var ex =
        new DocumentQuarantinedException(
            List.of(ReasonCode.HIDDEN_TEXT), ScreeningReport.empty(), "abc");
    assertThat(ex.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(ex.code()).isEqualTo("DOCUMENT_QUARANTINED");
    assertThat(ex.getMessage()).doesNotContain("HIDDEN_TEXT");
    assertThat(ex.withContentHash("def").contentHash()).isEqualTo("def");
    assertThat(ex.withContentHash("def").reasons()).containsExactly(ReasonCode.HIDDEN_TEXT);
  }
}
