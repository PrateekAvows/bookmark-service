package com.mytraining.bookmark.domain.events;

import java.time.Instant;

public sealed interface BookmarkEvent {

  record BookmarkAdded(
      String bookmarkId,
      String url,
      String title,
      Instant createdAt) implements BookmarkEvent {}

  record BookmarkArchived(
      String bookmarkId,
      Instant archivedAt) implements BookmarkEvent {}

  record BookmarkUnarchived(
      String bookmarkId,
      Instant unarchivedAt) implements BookmarkEvent {}
}
