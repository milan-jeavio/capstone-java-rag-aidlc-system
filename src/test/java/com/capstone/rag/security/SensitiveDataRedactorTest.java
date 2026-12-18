package com.capstone.rag.security;

import static com.capstone.rag.security.SensitiveEntityType.CREDIT_CARD;
import static com.capstone.rag.security.SensitiveEntityType.EMAIL;
import static com.capstone.rag.security.SensitiveEntityType.IBAN;
import static com.capstone.rag.security.SensitiveEntityType.SECRET;
import static com.capstone.rag.security.SensitiveEntityType.SSN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.capstone.rag.support.FakeSecrets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class SensitiveDataRedactorTest {

  private final SensitiveDataRedactor redactor = new SensitiveDataRedactor();

  @Test
  void eachEntityTypeGetsItsTypedMarker() {
    RedactionResult r =
        redactor.redact(
            "mail test.user@example.com phone +1 555 010 4477 ssn 123-45-6789 card 4111 1111 1111"
                + " 1111 iban GB82 WEST 1234 5698 7654 32");
    assertThat(r.text())
        .contains(
            "[REDACTED:EMAIL]",
            "[REDACTED:PHONE]",
            "[REDACTED:SSN]",
            "[REDACTED:CREDIT_CARD]",
            "[REDACTED:IBAN]")
        .doesNotContain("example.com", "123-45-6789", "4111", "GB82");
    assertThat(r.countsByType())
        .containsEntry(EMAIL, 1)
        .containsEntry(SSN, 1)
        .containsEntry(CREDIT_CARD, 1)
        .containsEntry(IBAN, 1);
  }

  @Test
  void numbersFailingTheirChecksumAreKept() {
    assertThat(redactor.redact("card 4111 1111 1111 1112 iban GB82 WEST 1234 5698 7654 33").text())
        .contains("4111 1111 1111 1112")
        .contains("GB82 WEST 1234 5698 7654 33");
  }

  @Test
  void invalidSsnAreasAreKept() {
    for (String ssn : List.of("000-12-3456", "666-12-3456", "900-12-3456", "123-00-4567")) {
      assertThat(redactor.redact("id " + ssn + " end").text()).as(ssn).doesNotContain("REDACTED");
    }
  }

  @Test
  void secretsInKnownFormatsAreRedacted() {
    List<String> secrets =
        List.of(
            FakeSecrets.githubStyleToken(),
            FakeSecrets.awsStyleKeyId(),
            FakeSecrets.openAiStyleKey(),
            FakeSecrets.jwt(),
            FakeSecrets.pemHeader(),
            FakeSecrets.bearerHeader(),
            FakeSecrets.connectionStringWithCredentials());
    for (String secret : secrets) {
      RedactionResult r = redactor.redact("value " + secret + " end");
      assertThat(r.text()).as(secret).contains("[REDACTED:SECRET]");
      assertThat(r.text()).as(secret).doesNotContain(secret.substring(secret.length() - 12));
      assertThat(r.countsByType()).as(secret).containsEntry(SECRET, 1);
    }
  }

  @Test
  void aPrivateKeyBlockIsRedactedWholeNotJustItsHeader() {
    RedactionResult r = redactor.redact("before " + FakeSecrets.pemBlock() + " after");
    assertThat(r.text()).isEqualTo("before [REDACTED:SECRET] after");
    assertThat(r.countsByType()).containsEntry(SECRET, 1);
  }

  @Test
  void aPrivateKeyBlockWithoutAnEndLineLosesItsBodyToo() {
    RedactionResult r = redactor.redact("before\n" + FakeSecrets.pemBlockWithoutEnd() + "\nafter");
    for (String line : FakeSecrets.pemBodyLines()) {
      assertThat(r.text()).doesNotContain(line);
    }
    assertThat(r.text()).contains("[REDACTED:SECRET]").endsWith("after");
  }

  @Test
  void manyPrivateKeyHeadersWithoutAnEndLineAreRedactedInLinearTime() {
    String text = (FakeSecrets.pemHeader() + " ordinary words follow here\n").repeat(10_000);
    RedactionResult r =
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> redactor.redact(text));
    assertThat(r.text()).doesNotContain("PRIVATE KEY");
    assertThat(r.countsByType()).containsEntry(SECRET, 10_000);
  }

  @Test
  void aPrivateKeyBlockStopsAtItsOwnEndLineAndLeavesLaterTextAlone() {
    String text =
        FakeSecrets.pemBlock() + "\nkeep this sentence\n" + FakeSecrets.pemBlockWithoutEnd();
    RedactionResult r = redactor.redact(text);
    assertThat(r.text()).isEqualTo("[REDACTED:SECRET]\nkeep this sentence\n[REDACTED:SECRET]");
  }

  @Test
  void tokenLookalikesWithoutTheRestOfTheShapeAreScannedInLinearTime() {
    List<String> hostile =
        List.of(
            "eyJ-".repeat(20_000),
            "eyJa.b-eyJa.b-".repeat(5_000),
            "a+".repeat(20_000) + "://",
            "a".repeat(20_000) + "@",
            "a.".repeat(10_000) + "@",
            "a@" + "b.".repeat(10_000));
    for (String text : hostile) {
      assertTimeoutPreemptively(Duration.ofSeconds(5), () -> redactor.redact(text));
    }
  }

  @Test
  void aJwtAfterAHyphenatedWordIsStillRedacted() {
    RedactionResult r = redactor.redact("session-" + FakeSecrets.jwt() + " end");
    assertThat(r.text()).doesNotContain("c2lnbmF0dXJl").contains("[REDACTED:SECRET]");
    assertThat(r.countsByType()).containsEntry(SECRET, 1);
  }

  @Test
  void aSchemeWithLeadingDigitsStillGetsItsCredentialsRedacted() {
    String url = "1" + FakeSecrets.connectionStringWithCredentials();
    assertThat(redactor.redact(url).countsByType()).containsEntry(SECRET, 1);
  }

  @Test
  void highEntropyKeyValueIsRedactedButPlainWordsAreNot() {
    RedactionResult r = redactor.redact(FakeSecrets.entropyKeyValue());
    assertThat(r.countsByType()).containsEntry(SECRET, 1);
    assertThat(r.text()).startsWith("api_token=").doesNotContain("q8Zx3Lk9");
    assertThat(redactor.redact("password: correcthorse").countsByType()).isEmpty();
  }

  @Test
  void cleanTextIsUnchangedWithEmptyCounts() {
    RedactionResult r = redactor.redact("Nothing sensitive here, only 2026 and page 12.");
    assertThat(r.text()).isEqualTo("Nothing sensitive here, only 2026 and page 12.");
    assertThat(r.countsByType()).isEmpty();
  }

  @Test
  void sameValueGivesSameMarker() {
    RedactionResult r = redactor.redact("a@example.com and a@example.com");
    assertThat(r.text()).isEqualTo("[REDACTED:EMAIL] and [REDACTED:EMAIL]");
    assertThat(r.countsByType()).containsEntry(EMAIL, 2);
  }
}
