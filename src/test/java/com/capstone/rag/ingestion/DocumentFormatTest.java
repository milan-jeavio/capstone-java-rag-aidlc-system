package com.capstone.rag.ingestion;

import static com.capstone.rag.ingestion.DocumentFormat.DOCX;
import static com.capstone.rag.ingestion.DocumentFormat.HTML;
import static com.capstone.rag.ingestion.DocumentFormat.PDF;
import static com.capstone.rag.ingestion.DocumentFormat.PPTX;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class DocumentFormatTest {

  private static byte[] zip(String entryName, String content) {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry(entryName));
      zip.write(content.getBytes(UTF_8));
      zip.closeEntry();
      zip.finish();
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static byte[] zipWithContentTypes(String kind) {
    return zip("[Content_Types].xml", "<Types>application/vnd." + kind + "</Types>");
  }

  private static byte[] bytes(String text) {
    return text.getBytes(UTF_8);
  }

  @Test
  void detectsEachFormatFromExtensionAndMagicBytes() {
    assertThat(DocumentFormat.detect("a.pdf", bytes("%PDF-1.4 x"))).isEqualTo(PDF);
    assertThat(DocumentFormat.detect("a.docx", zipWithContentTypes("wordprocessingml")))
        .isEqualTo(DOCX);
    assertThat(DocumentFormat.detect("a.pptx", zipWithContentTypes("presentationml")))
        .isEqualTo(PPTX);
    assertThat(DocumentFormat.detect("a.html", bytes("<html></html>"))).isEqualTo(HTML);
    assertThat(DocumentFormat.detect("a.htm", bytes("<p>x</p>"))).isEqualTo(HTML);
  }

  @Test
  void extensionIsCaseInsensitive() {
    assertThat(DocumentFormat.detect("REPORT.PDF", bytes("%PDF-1.7 x"))).isEqualTo(PDF);
  }

  static Stream<Arguments> rejected() {
    byte[] nulByte = new byte[] {'<', 'p', 0, '>'};
    return Stream.of(
        Arguments.of("a.pdf", bytes("<html></html>")),
        Arguments.of("a.docx", zipWithContentTypes("presentationml")),
        Arguments.of("a.pptx", zip("other.xml", "x")),
        Arguments.of("a.txt", bytes("text")),
        Arguments.of("noextension", bytes("%PDF-1.4 x")),
        Arguments.of("a.html", nulByte),
        Arguments.of("a.pdf", new byte[0]));
  }

  @ParameterizedTest
  @MethodSource("rejected")
  void rejectsMismatchesAndUnknownTypes(String name, byte[] bytes) {
    assertThatThrownBy(() -> DocumentFormat.detect(name, bytes))
        .isInstanceOf(DocumentSkippedException.class)
        .extracting(e -> ((DocumentSkippedException) e).reason())
        .isEqualTo(ReasonCode.UNSUPPORTED_TYPE);
  }
}
