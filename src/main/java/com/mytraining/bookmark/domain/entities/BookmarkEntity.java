package com.mytraining.bookmark.domain.entities;

import java.time.Instant;

import akka.javasdk.annotations.ComponentId;
import akka.javasdk.eventsourcedentity.EventSourcedEntity;

import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.ArchiveBookmark;
import com.mytraining.bookmark.domain.events.BookmarkEvent;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkAdded;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkArchived;
import com.mytraining.bookmark.domain.model.Bookmark;

@ComponentId("bookmark")
public class BookmarkEntity extends EventSourcedEntity<Bookmark, BookmarkEvent> {

  @Override
  public Bookmark emptyState() {
    return Bookmark.empty();
  }

  public Effect<String> add(AddBookmark command) {
    if (currentState().bookmarkId() != null) {
      return effects().error("Bookmark already exists");
    }
    if (isBlank(command.url())) {
      return effects().error("URL is required");
    }
    if (isBlank(command.title())) {
      return effects().error("Title is required");
    }

    String bookmarkId = commandContext().entityId();
    var event = new BookmarkAdded(
        bookmarkId,
        command.url(),
        command.title(),
        Instant.now());

    return effects()
        .persist(event)
        .thenReply(__ -> bookmarkId);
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
    };
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
