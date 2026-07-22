package com.mytraining.bookmark.domain.model;

import java.time.Instant;

public record Bookmark(
    String bookmarkId,
    String url,
    String title,
    boolean archived,
    Instant createdAt) {

  public static Bookmark empty() {
    return new Bookmark(null, null, null, false, null);
  }

  public Bookmark archive() {
    return new Bookmark(bookmarkId, url, title, true, createdAt);
  }

  public Bookmark unarchive() {
    return new Bookmark(bookmarkId, url, title, false, createdAt);
  }
}
