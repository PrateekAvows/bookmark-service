package com.mytraining.bookmark.domain.entities;

import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_CONFIRMED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_RELEASED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_RESERVED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.CONFIRMED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.NOT_OWNER;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RELEASED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RESERVED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RESERVATION_CANCELLED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.URL_TAKEN;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import akka.javasdk.testkit.KeyValueEntityTestKit;

import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ConfirmUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReleaseUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReserveUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.RestoreUrl;
import com.mytraining.bookmark.domain.model.BookmarkUrlReservation;
import com.mytraining.bookmark.domain.model.BookmarkUrlReservation.Status;
import com.mytraining.bookmark.domain.model.BookmarkUrls;

class BookmarkUrlReservationEntityTest {

  private static final String URL = "https://example.com/docs";
  private static final String RESERVATION_ID = BookmarkUrls.reservationId(URL);

  @Test
  void reservesAndConfirmsForOneOwnerIdempotently() {
    var testKit = newTestKit();

    var first = testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-1"));
    var retried = testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-1"));
    var confirmed = testKit.method(BookmarkUrlReservationEntity::confirm)
        .invoke(new ConfirmUrl("bookmark-1"));
    var confirmRetried = testKit.method(BookmarkUrlReservationEntity::confirm)
        .invoke(new ConfirmUrl("bookmark-1"));

    assertThat(first.getReply()).isEqualTo(RESERVED);
    assertThat(retried.getReply()).isEqualTo(ALREADY_RESERVED);
    assertThat(retried.stateWasUpdated()).isFalse();
    assertThat(confirmed.getReply()).isEqualTo(CONFIRMED);
    assertThat(confirmRetried.getReply()).isEqualTo(ALREADY_CONFIRMED);

    var state = testKit.getState();
    assertThat(state.status()).isEqualTo(Status.CONFIRMED);
    assertThat(state.bookmarkId()).isEqualTo("bookmark-1");
  }

  @Test
  void doesNotLetAnotherBookmarkTakeOrReleaseTheUrl() {
    var testKit = newTestKit();
    testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-1"));

    var conflict = testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-2"));
    var wrongRelease = testKit.method(BookmarkUrlReservationEntity::release)
        .invoke(new ReleaseUrl("bookmark-2"));

    assertThat(conflict.getReply()).isEqualTo(URL_TAKEN);
    assertThat(wrongRelease.getReply()).isEqualTo(NOT_OWNER);
    assertThat(testKit.getState().bookmarkId()).isEqualTo("bookmark-1");
  }

  @Test
  void releasesIdempotentlyAndAllowsReuse() {
    var testKit = newTestKit();
    testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-1"));

    var released = testKit.method(BookmarkUrlReservationEntity::release)
        .invoke(new ReleaseUrl("bookmark-1"));
    var retried = testKit.method(BookmarkUrlReservationEntity::release)
        .invoke(new ReleaseUrl("bookmark-1"));
    var lateReserve = testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-1"));
    var reused = testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-2"));

    assertThat(released.getReply()).isEqualTo(RELEASED);
    assertThat(retried.getReply()).isEqualTo(ALREADY_RELEASED);
    assertThat(lateReserve.getReply()).isEqualTo(RESERVATION_CANCELLED);
    assertThat(reused.getReply()).isEqualTo(RESERVED);
    assertThat(testKit.getState().bookmarkId()).isEqualTo("bookmark-2");
  }

  @Test
  void restoresAReleasedReservationOnlyForItsPreviousOwner() {
    var testKit = newTestKit();
    testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-1"));
    testKit.method(BookmarkUrlReservationEntity::release)
        .invoke(new ReleaseUrl("bookmark-1"));

    var wrongOwner = testKit.method(BookmarkUrlReservationEntity::restore)
        .invoke(new RestoreUrl(URL, "bookmark-2"));
    var restored = testKit.method(BookmarkUrlReservationEntity::restore)
        .invoke(new RestoreUrl(URL, "bookmark-1"));

    assertThat(wrongOwner.getReply()).isEqualTo(URL_TAKEN);
    assertThat(restored.getReply()).isEqualTo(RESERVED);
    assertThat(testKit.getState().bookmarkId()).isEqualTo("bookmark-1");
    assertThat(testKit.getState().status()).isEqualTo(Status.RESERVED);
  }

  @Test
  void rejectsAReservationStoredUnderTheWrongEntityId() {
    var testKit = KeyValueEntityTestKit.<BookmarkUrlReservation,
        BookmarkUrlReservationEntity>of("wrong-id", BookmarkUrlReservationEntity::new);

    var result = testKit.method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(URL, "bookmark-1"));

    assertThat(result.isError()).isTrue();
    assertThat(result.getError()).isEqualTo("Reservation ID does not match the URL");
  }

  private static KeyValueEntityTestKit<BookmarkUrlReservation,
      BookmarkUrlReservationEntity> newTestKit() {
    return KeyValueEntityTestKit.of(RESERVATION_ID, BookmarkUrlReservationEntity::new);
  }
}
