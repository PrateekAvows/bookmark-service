package com.mytraining.bookmark.domain.entities;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import akka.javasdk.testkit.EventSourcedTestKit;

import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmarkResult;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.ArchiveBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.UnarchiveBookmark;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkAdded;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkArchived;
import com.mytraining.bookmark.domain.events.BookmarkEvent.BookmarkUnarchived;
import com.mytraining.bookmark.domain.model.Bookmark;

class BookmarkEntityTest {

  private static final String BOOKMARK_ID = "bookmark-1";

  @Test
  void addsBookmark() {
    var testKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);

    var result = testKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://akka.io", "Akka"));

    assertThat(result.getReply()).isEqualTo(AddBookmarkResult.CREATED);

    var event = result.getNextEventOfType(BookmarkAdded.class);
    assertThat(event.bookmarkId()).isEqualTo(BOOKMARK_ID);
    assertThat(event.url()).isEqualTo("https://akka.io");
    assertThat(event.title()).isEqualTo("Akka");

    var state = (Bookmark) result.getUpdatedState();
    assertThat(state.bookmarkId()).isEqualTo(BOOKMARK_ID);
    assertThat(state.archived()).isFalse();
  }

  @Test
  void treatsAnExactAddRetryAsSuccess() {
    var testKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);
    var command = new AddBookmark("https://akka.io", "Akka");

    testKit.method(BookmarkEntity::add).invoke(command);
    var retried = testKit.method(BookmarkEntity::add).invoke(command);

    assertThat(retried.getReply()).isEqualTo(AddBookmarkResult.ALREADY_CREATED);
    assertThat(retried.didPersistEvents()).isFalse();
  }

  @Test
  void rejectsDifferentDataForAnExistingBookmark() {
    var testKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);
    testKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://akka.io", "Akka"));

    var result = testKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://example.com", "Example"));

    assertThat(result.getReply()).isEqualTo(AddBookmarkResult.BOOKMARK_ID_CONFLICT);
    assertThat(result.didPersistEvents()).isFalse();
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

  @Test
  void unarchivesBookmark() {
    var testKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);

    testKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://akka.io", "Akka"));

    testKit.method(BookmarkEntity::archive)
        .invoke(new ArchiveBookmark());

    var result = testKit.method(BookmarkEntity::unarchive)
        .invoke(new UnarchiveBookmark());

    assertThat(result.getReply()).isEqualTo("UNARCHIVED");

    var event = result.getNextEventOfType(BookmarkUnarchived.class);
    assertThat(event.bookmarkId()).isEqualTo(BOOKMARK_ID);

    var state = (Bookmark) result.getUpdatedState();
    assertThat(state.archived()).isFalse();
  }

  @Test
  void handlesUnarchiveWithoutCreatingExtraEvents() {
    var missingTestKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);
    var missing = missingTestKit.method(BookmarkEntity::unarchive)
        .invoke(new UnarchiveBookmark());

    assertThat(missing.isError()).isTrue();
    assertThat(missing.getError()).isEqualTo("Bookmark does not exist");

    var activeTestKit = EventSourcedTestKit.of(BOOKMARK_ID, BookmarkEntity::new);
    activeTestKit.method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://akka.io", "Akka"));
    var active = activeTestKit.method(BookmarkEntity::unarchive)
        .invoke(new UnarchiveBookmark());

    assertThat(active.getReply()).isEqualTo("ALREADY_ACTIVE");
    assertThat(active.didPersistEvents()).isFalse();
  }
}
