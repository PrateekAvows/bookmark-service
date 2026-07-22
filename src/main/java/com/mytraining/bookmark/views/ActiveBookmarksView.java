package com.mytraining.bookmark.views;

import java.time.Instant;
import java.util.List;

import akka.javasdk.annotations.ComponentId;
import akka.javasdk.annotations.Consume;
import akka.javasdk.annotations.Query;
import akka.javasdk.annotations.Table;
import akka.javasdk.view.TableUpdater;
import akka.javasdk.view.View;

import com.mytraining.bookmark.domain.entities.BookmarkEntity;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkAdded;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkArchived;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkUnarchived;

@ComponentId("active-bookmarks-view")
public class ActiveBookmarksView extends View {

  public record BookmarkRow(
      String bookmarkId,
      String url,
      String title,
      boolean archived,
      Instant createdAt) {

    public BookmarkRow archive() {
      return new BookmarkRow(bookmarkId, url, title, true, createdAt);
    }

    public BookmarkRow unarchive() {
      return new BookmarkRow(bookmarkId, url, title, false, createdAt);
    }
  }

  public record ActiveBookmarks(List<BookmarkRow> bookmarks) {}

  @Query("SELECT * AS bookmarks FROM active_bookmarks WHERE archived = false")
  public QueryEffect<ActiveBookmarks> getActive() {
    return queryResult();
  }

  @Table("active_bookmarks")
  @Consume.FromEventSourcedEntity(BookmarkEntity.class)
  public static class ActiveBookmarksUpdater extends TableUpdater<BookmarkRow> {

    public Effect<BookmarkRow> onEvent(BookmarkAdded event) {
      return effects().updateRow(new BookmarkRow(
          event.bookmarkId(),
          event.url(),
          event.title(),
          false,
          event.createdAt()));
    }

    public Effect<BookmarkRow> onEvent(BookmarkArchived event) {
      return effects().updateRow(rowState().archive());
    }

    public Effect<BookmarkRow> onEvent(BookmarkUnarchived event) {
      return effects().updateRow(rowState().unarchive());
    }
  }
}
