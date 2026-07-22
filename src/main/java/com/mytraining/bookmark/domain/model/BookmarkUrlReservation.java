package com.mytraining.bookmark.domain.model;

public record BookmarkUrlReservation(
    String normalizedUrl,
    String bookmarkId,
    Status status) {

  public enum Status {
    EMPTY,
    RESERVED,
    CONFIRMED,
    RELEASED
  }

  public static BookmarkUrlReservation empty() {
    return new BookmarkUrlReservation(null, null, Status.EMPTY);
  }

  public boolean belongsTo(String ownerId) {
    return bookmarkId != null && bookmarkId.equals(ownerId);
  }

  public BookmarkUrlReservation release() {
    return new BookmarkUrlReservation(normalizedUrl, bookmarkId, Status.RELEASED);
  }
}
