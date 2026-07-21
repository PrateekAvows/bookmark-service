package com.mytraining.bookmark.domain.entities;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import akka.javasdk.testkit.EventSourcedTestKit;

import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.ArchiveBookmark;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkAdded;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkArchived;
import com.mytraining.bookmark.domain.model.Bookmark;

class BookmarkEntityTest {

  private static final String BOOKMARK_ID = "bookmark-1";

  @Test
  void addsBookmark() {
    var testKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);

    var result = testKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://akka.io", "Akka"));

    assertThat(result.getReply()).isEqualTo(BOOKMARK_ID);

    var event = result.getNextEventOfType(BookmarkAdded.class);
    assertThat(event.bookmarkId()).isEqualTo(BOOKMARK_ID);
    assertThat(event.url()).isEqualTo("https://akka.io");
    assertThat(event.title()).isEqualTo("Akka");

    var state = (Bookmark) result.getUpdatedState();
    assertThat(state.bookmarkId()).isEqualTo(BOOKMARK_ID);
    assertThat(state.archived()).isFalse();
  }

  @Test
  void rejectsBlankFields() {
    var urlTestKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);
    var missingUrl = urlTestKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark(" ", "Akka"));

    assertThat(missingUrl.isError()).isTrue();
    assertThat(missingUrl.getError()).isEqualTo("URL is required");
    assertThat(missingUrl.didPersistEvents()).isFalse();

    var titleTestKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);
    var missingTitle = titleTestKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://akka.io", null));

    assertThat(missingTitle.isError()).isTrue();
    assertThat(missingTitle.getError()).isEqualTo("Title is required");
    assertThat(missingTitle.didPersistEvents()).isFalse();
  }

  @Test
  void archivesBookmarkOnce() {
    var testKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);
    testKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://akka.io", "Akka"));

    var result = testKit.method(BookmarkEntity::archive)
        .invoke(new ArchiveBookmark());

    assertThat(result.getReply()).isEqualTo("ARCHIVED");
    assertThat(result.getNextEventOfType(BookmarkArchived.class).bookmarkId())
        .isEqualTo(BOOKMARK_ID);

    var state = (Bookmark) result.getUpdatedState();
    assertThat(state.archived()).isTrue();

    var repeated = testKit.method(BookmarkEntity::archive)
        .invoke(new ArchiveBookmark());
    assertThat(repeated.getReply()).isEqualTo("ALREADY_ARCHIVED");
    assertThat(repeated.didPersistEvents()).isFalse();
  }
}
