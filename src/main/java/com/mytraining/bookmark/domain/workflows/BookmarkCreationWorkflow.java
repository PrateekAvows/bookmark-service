package com.mytraining.bookmark.domain.workflows;

import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_CONFIRMED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_RELEASED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_RESERVED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.CONFIRMED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RELEASED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RESERVED;
import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.RESERVATION_CANCELLED;

import java.time.Duration;

import akka.javasdk.annotations.ComponentId;
import akka.javasdk.client.ComponentClient;
import akka.javasdk.workflow.Workflow;

import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmarkResult;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ConfirmUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReleaseUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReserveUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.RestoreUrl;
import com.mytraining.bookmark.domain.entities.BookmarkEntity;
import com.mytraining.bookmark.domain.entities.BookmarkUrlReservationEntity;
import com.mytraining.bookmark.domain.model.Bookmark;
import com.mytraining.bookmark.domain.model.BookmarkUrls;

@ComponentId("bookmark-creation-workflow")
public class BookmarkCreationWorkflow
    extends Workflow<BookmarkCreationWorkflow.State> {

  public enum Status {
    RESERVING_URL,
    CREATING_BOOKMARK,
    CONFIRMING_URL,
    COMPENSATING,
    COMPLETED,
    FAILED
  }

  public record State(
      String bookmarkId,
      String normalizedUrl,
      String title,
      String reservationId,
      Status status,
      String failureReason) {

    State withStatus(Status nextStatus) {
      return new State(
          bookmarkId,
          normalizedUrl,
          title,
          reservationId,
          nextStatus,
          failureReason);
    }

    State failed(String reason) {
      return new State(
          bookmarkId,
          normalizedUrl,
          title,
          reservationId,
          Status.FAILED,
          reason);
    }

    State compensating(String reason) {
      return new State(
          bookmarkId,
          normalizedUrl,
          title,
          reservationId,
          Status.COMPENSATING,
          reason);
    }

    State completed() {
      return new State(
          bookmarkId,
          normalizedUrl,
          title,
          reservationId,
          Status.COMPLETED,
          null);
    }
  }

  public record StartBookmark(String url, String title) {}

  private enum CompensationAction {
    BOOKMARK_RECOVERED,
    RESERVATION_RELEASED
  }

  private record CompensationResult(
      String reason,
      CompensationAction action,
      ReservationResult reservationResult) {}

  static final String RESERVE_URL = "reserve-url";
  static final String SAVE_BOOKMARK = "save-bookmark";
  static final String CONFIRM_URL = "confirm-url";
  static final String BEGIN_COMPENSATION = "begin-compensation";
  static final String COMPENSATE = "compensate";
  static final String COMPENSATION_FAILED = "compensation-failed";

  private static final int MAX_RETRIES = 2;
  private static final Duration STEP_TIMEOUT = Duration.ofSeconds(10);
  private static final Duration WORKFLOW_TIMEOUT = Duration.ofMinutes(1);

  private final ComponentClient client;

  public BookmarkCreationWorkflow(ComponentClient client) {
    this.client = client;
  }

  @Override
  public WorkflowDef<State> definition() {
    return workflow()
        .addStep(
            reserveUrlStep(),
            maxRetries(MAX_RETRIES)
                .failoverTo(BEGIN_COMPENSATION, "URL reservation failed after retries"))
        .addStep(
            saveBookmarkStep(),
            maxRetries(MAX_RETRIES)
                .failoverTo(BEGIN_COMPENSATION, "Bookmark creation failed after retries"))
        .addStep(
            confirmUrlStep(),
            maxRetries(MAX_RETRIES)
                .failoverTo(BEGIN_COMPENSATION, "URL confirmation failed after retries"))
        .addStep(beginCompensationStep())
        .addStep(
            compensateStep(),
            maxRetries(MAX_RETRIES)
                .failoverTo(COMPENSATION_FAILED, "Compensation failed after retries"))
        .addStep(compensationFailedStep())
        .defaultStepTimeout(STEP_TIMEOUT)
        .timeout(WORKFLOW_TIMEOUT)
        .failoverTo(
            COMPENSATE,
            "Bookmark creation timed out",
            maxRetries(MAX_RETRIES));
  }

  public Effect<String> start(StartBookmark command) {
    if (command == null) {
      return effects().error("Bookmark data is required");
    }

    String normalizedUrl;
    String title;
    try {
      normalizedUrl = BookmarkUrls.normalize(command.url());
      title = normalizeTitle(command.title());
    } catch (IllegalArgumentException exception) {
      return effects().error(exception.getMessage());
    }

    String bookmarkId = commandContext().workflowId();
    if (currentState() != null) {
      if (currentState().bookmarkId().equals(bookmarkId)
          && currentState().normalizedUrl().equals(normalizedUrl)
          && currentState().title().equals(title)) {
        return effects().reply(bookmarkId);
      }
      return effects().error("Workflow already started with different bookmark data");
    }

    String reservationId = BookmarkUrls.reservationId(normalizedUrl);
    var initialState = new State(
        bookmarkId,
        normalizedUrl,
        title,
        reservationId,
        Status.RESERVING_URL,
        null);

    return effects()
        .updateState(initialState)
        .transitionTo(RESERVE_URL)
        .thenReply(bookmarkId);
  }

  public ReadOnlyEffect<State> get() {
    if (currentState() == null) {
      return effects().error("Bookmark creation workflow does not exist");
    }
    return effects().reply(currentState());
  }

  private Step reserveUrlStep() {
    return step(RESERVE_URL)
        .call(() -> client
            .forKeyValueEntity(currentState().reservationId())
            .method(BookmarkUrlReservationEntity::reserve)
            .invoke(new ReserveUrl(
                currentState().normalizedUrl(),
                currentState().bookmarkId())))
        .andThen(ReservationResult.class, result -> {
          if (result == RESERVED
              || result == ALREADY_RESERVED
              || result == ALREADY_CONFIRMED) {
            return effects()
                .updateState(currentState().withStatus(Status.CREATING_BOOKMARK))
                .transitionTo(SAVE_BOOKMARK);
          }

          if (result == RESERVATION_CANCELLED) {
            return effects().transitionTo(
                BEGIN_COMPENSATION,
                "A previous reservation attempt was compensated");
          }

          return effects()
              .updateState(currentState().failed(
                  "URL is already used by another bookmark"))
              .end();
        });
  }

  private Step saveBookmarkStep() {
    return step(SAVE_BOOKMARK)
        .call(() -> client
            .forEventSourcedEntity(currentState().bookmarkId())
            .method(BookmarkEntity::add)
            .invoke(new AddBookmark(
                currentState().normalizedUrl(),
                currentState().title())))
        .andThen(AddBookmarkResult.class, result -> {
          if (result == AddBookmarkResult.BOOKMARK_ID_CONFLICT) {
            return effects()
                .transitionTo(
                    BEGIN_COMPENSATION,
                    "Bookmark ID already belongs to different data");
          }

          return effects()
              .updateState(currentState().withStatus(Status.CONFIRMING_URL))
              .transitionTo(CONFIRM_URL);
        });
  }

  private Step confirmUrlStep() {
    return step(CONFIRM_URL)
        .call(() -> client
            .forKeyValueEntity(currentState().reservationId())
            .method(BookmarkUrlReservationEntity::confirm)
            .invoke(new ConfirmUrl(currentState().bookmarkId())))
        .andThen(ReservationResult.class, result -> {
          if (result == CONFIRMED || result == ALREADY_CONFIRMED) {
            return effects()
                .updateState(currentState().completed())
                .end();
          }

          return effects()
              .transitionTo(
                  BEGIN_COMPENSATION,
                  "URL reservation could not be confirmed: " + result);
        });
  }

  private Step beginCompensationStep() {
    return step(BEGIN_COMPENSATION)
        .call(String.class, reason -> reason)
        .andThen(String.class, reason -> effects()
            .updateState(currentState().compensating(reason))
            .transitionTo(COMPENSATE, reason));
  }

  private Step compensateStep() {
    return step(COMPENSATE)
        .call(String.class, reason -> {
          Bookmark bookmark = getBookmark();
          if (matchesCurrentWorkflow(bookmark)) {
            ReservationResult result = confirmOwnershipForExistingBookmark();
            return new CompensationResult(
                reason,
                CompensationAction.BOOKMARK_RECOVERED,
                result);
          }

          ReservationResult result = releaseReservation();
          return new CompensationResult(
              reason,
              CompensationAction.RESERVATION_RELEASED,
              result);
        })
        .andThen(CompensationResult.class, result -> {
          if (result.action() == CompensationAction.BOOKMARK_RECOVERED) {
            return effects().updateState(currentState().completed()).end();
          }

          String reason = result.reason();
          if (result.reservationResult() != RELEASED
              && result.reservationResult() != ALREADY_RELEASED) {
            reason += "; reservation release returned " + result.reservationResult();
          }

          return effects()
              .updateState(currentState().failed(reason))
              .end();
        });
  }

  private Step compensationFailedStep() {
    return step(COMPENSATION_FAILED)
        .call(String.class, reason -> reason)
        .andThen(String.class, reason -> effects()
            .updateState(currentState().failed(
                (currentState().failureReason() == null
                    ? "Workflow step failed"
                    : currentState().failureReason())
                    + "; " + reason
                    + "; manual cleanup may be required"))
            .end());
  }

  private Bookmark getBookmark() {
    return client
        .forEventSourcedEntity(currentState().bookmarkId())
        .method(BookmarkEntity::get)
        .invoke();
  }

  private boolean matchesCurrentWorkflow(Bookmark bookmark) {
    return bookmark.bookmarkId() != null
        && bookmark.url().equals(currentState().normalizedUrl())
        && bookmark.title().equals(currentState().title());
  }

  private ReservationResult confirmOwnershipForExistingBookmark() {
    ReservationResult reserveResult = client
        .forKeyValueEntity(currentState().reservationId())
        .method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(
            currentState().normalizedUrl(),
            currentState().bookmarkId()));

    if (reserveResult == RESERVATION_CANCELLED) {
      reserveResult = client
          .forKeyValueEntity(currentState().reservationId())
          .method(BookmarkUrlReservationEntity::restore)
          .invoke(new RestoreUrl(
              currentState().normalizedUrl(),
              currentState().bookmarkId()));
    }

    boolean ownsReservation = reserveResult == RESERVED
        || reserveResult == ALREADY_RESERVED
        || reserveResult == ALREADY_CONFIRMED;
    if (!ownsReservation) {
      throw new IllegalStateException(
          "Cannot recover URL ownership for existing bookmark: " + reserveResult);
    }

    ReservationResult confirmResult = client
        .forKeyValueEntity(currentState().reservationId())
        .method(BookmarkUrlReservationEntity::confirm)
        .invoke(new ConfirmUrl(currentState().bookmarkId()));
    if (confirmResult != CONFIRMED && confirmResult != ALREADY_CONFIRMED) {
      throw new IllegalStateException(
          "Cannot confirm URL ownership for existing bookmark: " + confirmResult);
    }
    return confirmResult;
  }

  private ReservationResult releaseReservation() {
    return client
        .forKeyValueEntity(currentState().reservationId())
        .method(BookmarkUrlReservationEntity::release)
        .invoke(new ReleaseUrl(currentState().bookmarkId()));
  }

  private static String normalizeTitle(String value) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Title is required");
    }
    return value.trim();
  }
}
