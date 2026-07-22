package com.mytraining.bookmark.consumers;

import akka.javasdk.annotations.ComponentId;
import akka.javasdk.annotations.Consume;
import akka.javasdk.consumer.Consumer;

import com.mytraining.bookmark.domain.entities.BookmarkEntity;
import com.mytraining.bookmark.domain.events.BookmarkEvent;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkAdded;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkArchived;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkUnarchived;

@ComponentId("bookmark-audit-consumer")
@Consume.FromEventSourcedEntity(BookmarkEntity.class)
public class BookmarkAuditConsumer extends Consumer {

  private static final System.Logger LOGGER =
      System.getLogger(BookmarkAuditConsumer.class.getName());

  public Effect onEvent(BookmarkEvent event) {
    return switch (event) {
      case BookmarkAdded added -> audit(
          "bookmark.added id=" + added.bookmarkId()
              + " createdAt=" + added.createdAt());
      case BookmarkArchived archived -> audit(
          "bookmark.archived id=" + archived.bookmarkId()
              + " archivedAt=" + archived.archivedAt());
      case BookmarkUnarchived unarchived -> audit(
          "bookmark.unarchived id=" + unarchived.bookmarkId()
              + " unarchivedAt=" + unarchived.unarchivedAt());
    };
  }

  private Effect audit(String entry) {
    LOGGER.log(System.Logger.Level.INFO, entry);
    return effects().done();
  }
}
