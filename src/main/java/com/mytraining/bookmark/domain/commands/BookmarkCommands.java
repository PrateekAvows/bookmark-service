package com.mytraining.bookmark.domain.commands;

public final class BookmarkCommands {

  private BookmarkCommands() {}

  public record AddBookmark(String url, String title) {}

  public enum AddBookmarkResult {
    CREATED,
    ALREADY_CREATED,
    BOOKMARK_ID_CONFLICT
  }

  public record ArchiveBookmark() {}

  public record UnarchiveBookmark() {}
}
