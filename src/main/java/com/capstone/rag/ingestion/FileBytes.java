package com.capstone.rag.ingestion;

import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.Resource;

/** Bounded file reading: never reads more than one byte past the size limit. */
final class FileBytes {

  private FileBytes() {}

  static byte[] read(Resource file, long maxBytes) {
    try (InputStream in = file.getInputStream()) {
      byte[] bytes = in.readNBytes((int) Math.min(maxBytes + 1, Integer.MAX_VALUE - 8));
      if (bytes.length > maxBytes) {
        throw new DocumentSkippedException(ReasonCode.TOO_LARGE, null);
      }
      return bytes;
    } catch (IOException e) {
      throw new DocumentSkippedException(ReasonCode.PARSE_FAILED, e);
    }
  }
}
