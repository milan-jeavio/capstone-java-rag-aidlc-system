package com.capstone.rag.support;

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
