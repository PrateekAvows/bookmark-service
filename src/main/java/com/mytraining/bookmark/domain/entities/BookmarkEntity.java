package com.mytraining.bookmark.domain.entities;

import java.time.Instant;
import java.util.Objects;

import akka.javasdk.annotations.ComponentId;
import akka.javasdk.eventsourcedentity.EventSourcedEntity;

import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmarkResult;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.ArchiveBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.UnarchiveBookmark;
import com.mytraining.bookmark.domain.events.BookmarkEvent;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkAdded;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkArchived;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkUnarchived;
import com.mytraining.bookmark.domain.model.Bookmark;

@ComponentId("bookmark")
public class BookmarkEntity extends EventSourcedEntity<Bookmark, BookmarkEvent> {

  @Override
  public Bookmark emptyState() {
    return Bookmark.empty();
  }

  public Effect<AddBookmarkResult> add(AddBookmark command) {
    if (isBlank(command.url())) {
      return effects().error("URL is required");
    }
    if (isBlank(command.title())) {
      return effects().error("Title is required");
    }
    if (currentState().bookmarkId() != null) {
      boolean exactReplay = Objects.equals(currentState().url(), command.url())
          && Objects.equals(currentState().title(), command.title());
      return exactReplay
          ? effects().reply(AddBookmarkResult.ALREADY_CREATED)
          : effects().reply(AddBookmarkResult.BOOKMARK_ID_CONFLICT);
    }

    String bookmarkId = commandContext().entityId();
    var event = new BookmarkAdded(
        bookmarkId,
        command.url(),
        command.title(),
        Instant.now());

    return effects()
        .persist(event)
        .thenReply(__ -> AddBookmarkResult.CREATED);
  }

  public Effect<String> archive(ArchiveBookmark command) {
    if (currentState().bookmarkId() == null) {
      return effects().error("Bookmark does not exist");
    }
    if (currentState().archived()) {
      return effects().reply("ALREADY_ARCHIVED");
    }

    var event = new BookmarkArchived(
        currentState().bookmarkId(),
        Instant.now());

    return effects()
        .persist(event)
        .thenReply(__ -> "ARCHIVED");
  }

  public ReadOnlyEffect<Bookmark> get() {
    return effects().reply(currentState());
  }

  public Effect<String> unarchive(UnarchiveBookmark command) {
    if (currentState().bookmarkId() == null) {
      return effects().error("Bookmark does not exist");
    }

    if (!currentState().archived()) {
      return effects().reply("ALREADY_ACTIVE");
    }

    var event = new BookmarkUnarchived(
        currentState().bookmarkId(),
        Instant.now());

    return effects()
        .persist(event)
        .thenReply(__ -> "UNARCHIVED");
  }

  @Override
  public Bookmark applyEvent(BookmarkEvent event) {
    return switch (event) {
      case BookmarkAdded added -> new Bookmark(
          added.bookmarkId(),
          added.url(),
          added.title(),
          false,
          added.createdAt());
      case BookmarkArchived ignored -> currentState().archive();
      case BookmarkUnarchived ignored -> currentState().unarchive();
    };
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
