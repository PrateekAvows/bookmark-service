package com.mytraining.bookmark.domain.entities;

import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_CONFIRMED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_RELEASED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_RESERVED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.CONFIRMED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.NOT_OWNER;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.NOT_RESERVED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RELEASED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RESERVATION_CANCELLED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RESERVED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.URL_TAKEN;

import akka.javasdk.annotations.ComponentId;
import akka.javasdk.keyvalueentity.KeyValueEntity;

import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ConfirmUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReleaseUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReserveUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.RestoreUrl;
import com.mytraining.bookmark.domain.model.BookmarkUrlReservation;
import com.mytraining.bookmark.domain.model.BookmarkUrlReservation.Status;
import com.mytraining.bookmark.domain.model.BookmarkUrls;

@ComponentId("bookmark-url-reservation")
public class BookmarkUrlReservationEntity
    extends KeyValueEntity<BookmarkUrlReservation> {

  @Override
  public BookmarkUrlReservation emptyState() {
    return BookmarkUrlReservation.empty();
  }

  public Effect<ReservationResult> reserve(ReserveUrl command) {
    if (command == null
        || isBlank(command.normalizedUrl())
        || isBlank(command.bookmarkId())) {
      return effects().error("URL and bookmark ID are required");
    }

    String normalizedUrl;
    try {
      normalizedUrl = BookmarkUrls.normalize(command.normalizedUrl());
    } catch (IllegalArgumentException exception) {
      return effects().error(exception.getMessage());
    }
    if (!normalizedUrl.equals(command.normalizedUrl())) {
      return effects().error("URL must be normalized before it is reserved");
    }

    String expectedEntityId = BookmarkUrls.reservationId(normalizedUrl);
    if (!expectedEntityId.equals(commandContext().entityId())) {
      return effects().error("Reservation ID does not match the URL");
    }
    if (currentState().status() != Status.EMPTY
        && !currentState().normalizedUrl().equals(normalizedUrl)) {
      return effects().error("Reservation ID collision detected");
    }

    boolean canBeClaimed = currentState().status() == Status.EMPTY
        || (currentState().status() == Status.RELEASED
            && !currentState().belongsTo(command.bookmarkId()));
    if (canBeClaimed) {
      var reservation = new BookmarkUrlReservation(
          normalizedUrl,
          command.bookmarkId(),
          Status.RESERVED);
      return effects().updateState(reservation).thenReply(RESERVED);
    }

    if (currentState().status() == Status.RELEASED) {
      return effects().reply(RESERVATION_CANCELLED);
    }

    if (currentState().belongsTo(command.bookmarkId())
        && currentState().normalizedUrl().equals(command.normalizedUrl())) {
      ReservationResult result = currentState().status() == Status.CONFIRMED
          ? ALREADY_CONFIRMED
          : ALREADY_RESERVED;
      return effects().reply(result);
    }

    return effects().reply(URL_TAKEN);
  }

  public Effect<ReservationResult> confirm(ConfirmUrl command) {
    if (command == null || isBlank(command.bookmarkId())) {
      return effects().error("Bookmark ID is required");
    }
    if (currentState().status() == Status.EMPTY
        || currentState().status() == Status.RELEASED) {
      return effects().reply(NOT_RESERVED);
    }
    if (!currentState().belongsTo(command.bookmarkId())) {
      return effects().reply(NOT_OWNER);
    }
    if (currentState().status() == Status.CONFIRMED) {
      return effects().reply(ALREADY_CONFIRMED);
    }

    var confirmed = new BookmarkUrlReservation(
        currentState().normalizedUrl(),
        currentState().bookmarkId(),
        Status.CONFIRMED);
    return effects().updateState(confirmed).thenReply(CONFIRMED);
  }

  public Effect<ReservationResult> restore(RestoreUrl command) {
    if (command == null
        || isBlank(command.normalizedUrl())
        || isBlank(command.bookmarkId())) {
      return effects().error("URL and bookmark ID are required");
    }

    String normalizedUrl;
    try {
      normalizedUrl = BookmarkUrls.normalize(command.normalizedUrl());
    } catch (IllegalArgumentException exception) {
      return effects().error(exception.getMessage());
    }
    if (!normalizedUrl.equals(command.normalizedUrl())) {
      return effects().error("URL must be normalized before it is restored");
    }
    if (!BookmarkUrls.reservationId(normalizedUrl).equals(commandContext().entityId())) {
      return effects().error("Reservation ID does not match the URL");
    }
    if (currentState().status() != Status.EMPTY
        && !currentState().normalizedUrl().equals(normalizedUrl)) {
      return effects().error("Reservation ID collision detected");
    }

    boolean canBeRestored = currentState().status() == Status.EMPTY
        || (currentState().status() == Status.RELEASED
            && currentState().belongsTo(command.bookmarkId()));
    if (canBeRestored) {
      var reservation = new BookmarkUrlReservation(
          normalizedUrl,
          command.bookmarkId(),
          Status.RESERVED);
      return effects().updateState(reservation).thenReply(RESERVED);
    }

    if (currentState().belongsTo(command.bookmarkId())) {
      ReservationResult result = currentState().status() == Status.CONFIRMED
          ? ALREADY_CONFIRMED
          : ALREADY_RESERVED;
      return effects().reply(result);
    }

    return effects().reply(URL_TAKEN);
  }

  public Effect<ReservationResult> release(ReleaseUrl command) {
    if (command == null || isBlank(command.bookmarkId())) {
      return effects().error("Bookmark ID is required");
    }
    if (currentState().status() == Status.EMPTY) {
      return effects().reply(ALREADY_RELEASED);
    }
    if (!currentState().belongsTo(command.bookmarkId())) {
      return effects().reply(NOT_OWNER);
    }
    if (currentState().status() == Status.RELEASED) {
      return effects().reply(ALREADY_RELEASED);
    }

    return effects()
        .updateState(currentState().release())
        .thenReply(RELEASED);
  }

  public ReadOnlyEffect<BookmarkUrlReservation> get() {
    return effects().reply(currentState());
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
