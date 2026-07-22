package com.mytraining.bookmark.domain.model;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

public final class BookmarkUrls {

  private BookmarkUrls() {}

  public static String normalize(String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("URL is required");
    }

    try {
      URI parsed = new URI(value.trim()).normalize();
      String scheme = lowerCase(parsed.getScheme());
      String host = lowerCase(parsed.getHost());

      if (!("http".equals(scheme) || "https".equals(scheme)) || host == null) {
        throw new IllegalArgumentException("URL must be an absolute HTTP or HTTPS URL");
      }
      if (parsed.getUserInfo() != null) {
        throw new IllegalArgumentException("URL must not contain user information");
      }

      int port = parsed.getPort();
      if (("http".equals(scheme) && port == 80)
          || ("https".equals(scheme) && port == 443)) {
        port = -1;
      }

      String path = parsed.getRawPath();
      if (path == null || path.isEmpty()) {
        path = "/";
      }

      return new URI(
          scheme,
          null,
          host,
          port,
          path,
          parsed.getRawQuery(),
          null).toASCIIString();
    } catch (URISyntaxException exception) {
      throw new IllegalArgumentException("URL is invalid", exception);
    }
  }

  public static String reservationId(String normalizedUrl) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(normalizedUrl.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is not available", exception);
    }
  }

  private static String lowerCase(String value) {
    return value == null ? null : value.toLowerCase(Locale.ROOT);
  }
}
