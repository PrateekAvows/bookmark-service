package com.mytraining.bookmark.domain.workflows;

import static com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReservationResult.ALREADY_CONFIRMED;
import static com.mytraining.bookmark.domain.workflows.BookmarkCreationWorkflow.Status.COMPLETED;
import static com.mytraining.bookmark.domain.workflows.BookmarkCreationWorkflow.Status.FAILED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import akka.javasdk.testkit.TestKitSupport;

import com.mytraining.bookmark.api.BookmarkEndpoint.AddBookmarkRequest;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.ArchiveBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.UnarchiveBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReserveUrl;
import com.mytraining.bookmark.domain.commands.BookmarkUrlReservationCommands.ReleaseUrl;
import com.mytraining.bookmark.domain.entities.BookmarkEntity;
import com.mytraining.bookmark.domain.entities.BookmarkUrlReservationEntity;
import com.mytraining.bookmark.domain.model.BookmarkUrlReservation.Status;
import com.mytraining.bookmark.domain.model.BookmarkUrls;
import com.mytraining.bookmark.domain.workflows.BookmarkCreationWorkflow.StartBookmark;
import com.mytraining.bookmark.views.ActiveBookmarksView;

public class BookmarkCreationWorkflowIntegrationTest extends TestKitSupport {

  private static final Duration WORKFLOW_WAIT = Duration.ofSeconds(30);

  @Test
  void startsAndReadsTheWorkflowThroughHttp() {
    String bookmarkId = uniqueId("http");
    String url = "https://http.example/" + bookmarkId;

    var createResponse = httpClient.POST("/bookmarks/" + bookmarkId)
        .withRequestBody(new AddBookmarkRequest(url, "HTTP bookmark"))
        .responseBodyAs(String.class)
        .invoke();

    assertThat(createResponse.status().intValue()).isEqualTo(200);
    assertThat(createResponse.body()).isEqualTo(bookmarkId);

    Awaitility.await()
        .ignoreExceptions()
        .atMost(WORKFLOW_WAIT)
        .untilAsserted(() -> {
          var statusResponse = httpClient
              .GET("/bookmarks/" + bookmarkId + "/creation")
              .responseBodyAs(BookmarkCreationWorkflow.State.class)
              .invoke();
          assertThat(statusResponse.status().intValue()).isEqualTo(200);
          assertThat(statusResponse.body().status()).isEqualTo(COMPLETED);
        });

    var getResponse = httpClient.GET("/bookmarks/" + bookmarkId)
        .responseBodyAs(com.mytraining.bookmark.domain.model.Bookmark.class)
        .invoke();
    assertThat(getResponse.status().intValue()).isEqualTo(200);
    assertThat(getResponse.body().url()).isEqualTo(BookmarkUrls.normalize(url));
  }

  @Test
  void createsBookmarkAndConfirmsItsUrlReservation() {
    String bookmarkId = uniqueId("happy");
    String requestedUrl = "HTTPS://Example.COM:443/docs/../akka#overview";
    String normalizedUrl = "https://example.com/akka";
    var command = new StartBookmark(requestedUrl, "  Akka guide  ");

    String reply = start(bookmarkId, command);
    String retriedReply = start(bookmarkId, command);

    assertThat(reply).isEqualTo(bookmarkId);
    assertThat(retriedReply).isEqualTo(bookmarkId);

    awaitStatus(bookmarkId, COMPLETED);

    var bookmark = componentClient
        .forEventSourcedEntity(bookmarkId)
        .method(BookmarkEntity::get)
        .invoke();
    assertThat(bookmark.url()).isEqualTo(normalizedUrl);
    assertThat(bookmark.title()).isEqualTo("Akka guide");
    assertThat(bookmark.archived()).isFalse();

    var reservation = componentClient
        .forKeyValueEntity(BookmarkUrls.reservationId(normalizedUrl))
        .method(BookmarkUrlReservationEntity::get)
        .invoke();
    assertThat(reservation.bookmarkId()).isEqualTo(bookmarkId);
    assertThat(reservation.status()).isEqualTo(Status.CONFIRMED);

    Awaitility.await()
        .ignoreExceptions()
        .atMost(WORKFLOW_WAIT)
        .untilAsserted(() -> {
          var active = componentClient.forView()
              .method(ActiveBookmarksView::getActive)
              .invoke();
          assertThat(active.bookmarks())
              .anySatisfy(row -> assertThat(row.bookmarkId()).isEqualTo(bookmarkId));
        });
  }

  @Test
  void rejectsASecondBookmarkForTheSameNormalizedUrl() {
    String firstId = uniqueId("owner");
    String secondId = uniqueId("duplicate");
    String firstUrl = "https://duplicate.example/path#first";
    String equivalentUrl = "HTTPS://DUPLICATE.EXAMPLE:443/path#second";

    start(firstId, new StartBookmark(firstUrl, "First"));
    awaitStatus(firstId, COMPLETED);

    start(secondId, new StartBookmark(equivalentUrl, "Second"));
    var failed = awaitStatus(secondId, FAILED);

    assertThat(failed.failureReason())
        .isEqualTo("URL is already used by another bookmark");

    var missingBookmark = componentClient
        .forEventSourcedEntity(secondId)
        .method(BookmarkEntity::get)
        .invoke();
    assertThat(missingBookmark.bookmarkId()).isNull();

    String normalizedUrl = BookmarkUrls.normalize(firstUrl);
    var reservation = componentClient
        .forKeyValueEntity(BookmarkUrls.reservationId(normalizedUrl))
        .method(BookmarkUrlReservationEntity::get)
        .invoke();
    assertThat(reservation.bookmarkId()).isEqualTo(firstId);
  }

  @RepeatedTest(3)
  void letsOnlyOneOfTwoConcurrentWorkflowsOwnTheUrl() {
    String firstId = uniqueId("race-a");
    String secondId = uniqueId("race-b");
    String url = "https://race.example/" + UUID.randomUUID();

    start(firstId, new StartBookmark(url, "First contender"));
    start(secondId, new StartBookmark(url, "Second contender"));

    Awaitility.await()
        .ignoreExceptions()
        .atMost(WORKFLOW_WAIT)
        .untilAsserted(() -> assertThat(List.of(
            getWorkflow(firstId).status(),
            getWorkflow(secondId).status()))
            .allMatch(status -> status == COMPLETED || status == FAILED));

    var first = getWorkflow(firstId);
    var second = getWorkflow(secondId);
    assertThat(List.of(first.status(), second.status()))
        .containsExactlyInAnyOrder(COMPLETED, FAILED);

    String winnerId = first.status() == COMPLETED ? firstId : secondId;
    String loserId = first.status() == FAILED ? firstId : secondId;
    String reservationId = BookmarkUrls.reservationId(BookmarkUrls.normalize(url));

    var reservation = componentClient
        .forKeyValueEntity(reservationId)
        .method(BookmarkUrlReservationEntity::get)
        .invoke();
    assertThat(reservation.bookmarkId()).isEqualTo(winnerId);
    assertThat(reservation.status()).isEqualTo(Status.CONFIRMED);

    var loser = componentClient
        .forEventSourcedEntity(loserId)
        .method(BookmarkEntity::get)
        .invoke();
    assertThat(loser.bookmarkId()).isNull();
  }

  @Test
  void archiveAndUnarchiveKeepTheUrlOwnedByTheOriginalBookmark() {
    String ownerId = uniqueId("archive-owner");
    String otherId = uniqueId("archive-other");
    String url = "https://archive.example/" + UUID.randomUUID();

    start(ownerId, new StartBookmark(url, "Owner"));
    awaitStatus(ownerId, COMPLETED);

    var archived = componentClient.forEventSourcedEntity(ownerId)
        .method(BookmarkEntity::archive)
        .invoke(new ArchiveBookmark());
    assertThat(archived).isEqualTo("ARCHIVED");

    start(otherId, new StartBookmark(url, "Other"));
    awaitStatus(otherId, FAILED);

    var unarchived = componentClient.forEventSourcedEntity(ownerId)
        .method(BookmarkEntity::unarchive)
        .invoke(new UnarchiveBookmark());
    assertThat(unarchived).isEqualTo("UNARCHIVED");

    String reservationId = BookmarkUrls.reservationId(BookmarkUrls.normalize(url));
    var reservation = componentClient
        .forKeyValueEntity(reservationId)
        .method(BookmarkUrlReservationEntity::get)
        .invoke();
    assertThat(reservation.bookmarkId()).isEqualTo(ownerId);
    assertThat(reservation.status()).isEqualTo(Status.CONFIRMED);
  }

  @Test
  void releasesReservationWhenBookmarkCreationCannotComplete() {
    String conflictingId = uniqueId("conflict");
    String desiredUrl = "https://compensation.example/" + UUID.randomUUID();

    componentClient.forEventSourcedEntity(conflictingId)
        .method(BookmarkEntity::add)
        .invoke(new AddBookmark("https://existing.example/", "Existing"));

    start(conflictingId, new StartBookmark(desiredUrl, "Desired"));
    var failed = awaitStatus(conflictingId, FAILED);

    assertThat(failed.failureReason())
        .isEqualTo("Bookmark ID already belongs to different data");

    var existingBookmark = componentClient
        .forEventSourcedEntity(conflictingId)
        .method(BookmarkEntity::get)
        .invoke();
    assertThat(existingBookmark.url()).isEqualTo("https://existing.example/");
    assertThat(existingBookmark.archived()).isFalse();

    String normalizedUrl = BookmarkUrls.normalize(desiredUrl);
    String reservationId = BookmarkUrls.reservationId(normalizedUrl);
    var releasedReservation = componentClient
        .forKeyValueEntity(reservationId)
        .method(BookmarkUrlReservationEntity::get)
        .invoke();
    assertThat(releasedReservation.status()).isEqualTo(Status.RELEASED);

    String replacementId = uniqueId("replacement");
    start(replacementId, new StartBookmark(desiredUrl, "Replacement"));
    awaitStatus(replacementId, COMPLETED);

    var replacementReservation = componentClient
        .forKeyValueEntity(reservationId)
        .method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(normalizedUrl, replacementId));
    assertThat(replacementReservation).isEqualTo(ALREADY_CONFIRMED);
  }

  @Test
  void rollsForwardWhenTheBookmarkExistsAfterAReleasedAttempt() {
    String bookmarkId = uniqueId("roll-forward");
    String url = BookmarkUrls.normalize(
        "https://recovery.example/" + UUID.randomUUID());
    String reservationId = BookmarkUrls.reservationId(url);

    componentClient.forEventSourcedEntity(bookmarkId)
        .method(BookmarkEntity::add)
        .invoke(new AddBookmark(url, "Recovered"));
    componentClient.forKeyValueEntity(reservationId)
        .method(BookmarkUrlReservationEntity::reserve)
        .invoke(new ReserveUrl(url, bookmarkId));
    componentClient.forKeyValueEntity(reservationId)
        .method(BookmarkUrlReservationEntity::release)
        .invoke(new ReleaseUrl(bookmarkId));

    start(bookmarkId, new StartBookmark(url, "Recovered"));
    var state = awaitStatus(bookmarkId, COMPLETED);

    assertThat(state.failureReason()).isNull();
    var reservation = componentClient.forKeyValueEntity(reservationId)
        .method(BookmarkUrlReservationEntity::get)
        .invoke();
    assertThat(reservation.bookmarkId()).isEqualTo(bookmarkId);
    assertThat(reservation.status()).isEqualTo(Status.CONFIRMED);
  }

  @Test
  void rejectsInvalidStartsAndMissingWorkflowReads() {
    String invalidId = uniqueId("invalid");
    assertThatThrownBy(() -> start(
        invalidId,
        new StartBookmark("ftp://example.com/file", "Invalid")))
        .hasMessageContaining("URL must be an absolute HTTP or HTTPS URL");

    String startedId = uniqueId("different-retry");
    start(startedId, new StartBookmark("https://start.example/one", "One"));
    assertThatThrownBy(() -> start(
        startedId,
        new StartBookmark("https://start.example/two", "Two")))
        .hasMessageContaining("Workflow already started with different bookmark data");

    assertThatThrownBy(() -> getWorkflow(uniqueId("missing")))
        .hasMessageContaining("Bookmark creation workflow does not exist");
  }

  private String start(String bookmarkId, StartBookmark command) {
    return componentClient.forWorkflow(bookmarkId)
        .method(BookmarkCreationWorkflow::start)
        .invoke(command);
  }

  private BookmarkCreationWorkflow.State awaitStatus(
      String bookmarkId,
      BookmarkCreationWorkflow.Status expectedStatus) {
    Awaitility.await()
        .ignoreExceptions()
        .atMost(WORKFLOW_WAIT)
        .untilAsserted(() -> assertThat(getWorkflow(bookmarkId).status())
            .isEqualTo(expectedStatus));
    return getWorkflow(bookmarkId);
  }

  private BookmarkCreationWorkflow.State getWorkflow(String bookmarkId) {
    return componentClient.forWorkflow(bookmarkId)
        .method(BookmarkCreationWorkflow::get)
        .invoke();
  }

  private static String uniqueId(String prefix) {
    return prefix + "-" + UUID.randomUUID();
  }
}
