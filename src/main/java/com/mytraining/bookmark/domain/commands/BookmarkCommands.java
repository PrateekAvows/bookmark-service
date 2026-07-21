package com.mytraining.bookmark.domain.commands;

public final class BookmarkCommands {

  private BookmarkCommands() {}

  public record AddBookmark(String url, String title) {}

  public record ArchiveBookmark() {}
}
