package com.capstone.rag.support;

import java.util.List;

/**
 * Fake secrets in real provider formats. Each value is assembled from parts at runtime so that no
 * literal in a provider format exists in any source file (DATA-37, DATA-38).
 */
public final class FakeSecrets {

  private static final String BODY = "abcdEFGH1234ijklMNOP5678";

  private FakeSecrets() {}

  public static String githubStyleToken() {
    return "gh" + "p_" + "a1b2".repeat(9);
  }

  public static String awsStyleKeyId() {
    return "AK" + "IA" + "ABCDEFGH12345678";
  }

  public static String openAiStyleKey() {
    return "s" + "k-" + BODY;
  }

  public static String jwt() {
    return "ey"
        + "J"
        + "hbGciOiJIUzI1NiJ9"
        + "."
        + "ey"
        + "J"
        + "zdWIiOiJ0ZXN0In0"
        + "."
        + "c2lnbmF0dXJl";
  }

  public static String pemHeader() {
    return "-----BEGIN " + "RSA PRIVATE" + " KEY-----";
  }

  public static String pemEnd() {
    return "-----END " + "RSA PRIVATE" + " KEY-----";
  }

  /** Base64-looking key body lines; none of them is in a provider format. */
  public static List<String> pemBodyLines() {
    return List.of("QUJD".repeat(16), "REVG".repeat(16), "R0hJ".repeat(8) + "Sg==");
  }

  public static String pemBlock() {
    return pemHeader() + "\n" + String.join("\n", pemBodyLines()) + "\n" + pemEnd();
  }

  public static String pemBlockWithoutEnd() {
    return pemHeader() + "\n" + String.join("\n", pemBodyLines());
  }

  public static String bearerHeader() {
    return "Authorization: Bearer " + BODY;
  }

  public static String connectionStringWithCredentials() {
    return "postgres" + "://" + "app_user:" + "pa55w0rd" + "@db.example.com/app";
  }

  public static String entropyKeyValue() {
    return "api_token=" + "q8Zx3Lk9Wm2Vb7Nc4Rt6Yp1H";
  }
}
