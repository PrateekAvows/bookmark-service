package com.mytraining.bookmark.domain.commands;

public final class BookmarkUrlReservationCommands {

  private BookmarkUrlReservationCommands() {}

  public record ReserveUrl(String normalizedUrl, String bookmarkId) {}

  public record RestoreUrl(String normalizedUrl, String bookmarkId) {}

  public record ConfirmUrl(String bookmarkId) {}

  public record ReleaseUrl(String bookmarkId) {}

  public enum ReservationResult {
    RESERVED,
    ALREADY_RESERVED,
    URL_TAKEN,
    CONFIRMED,
    ALREADY_CONFIRMED,
    RELEASED,
    ALREADY_RELEASED,
    RESERVATION_CANCELLED,
    NOT_RESERVED,
    NOT_OWNER
  }
}
