package com.mytraining.bookmark.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BookmarkUrlsTest {

  @Test
  void normalizesEquivalentUrls() {
    String first = BookmarkUrls.normalize(" HTTPS://Example.COM:443/a/../docs#intro ");
    String second = BookmarkUrls.normalize("https://example.com/docs");

    assertThat(first).isEqualTo("https://example.com/docs");
    assertThat(second).isEqualTo(first);
    assertThat(BookmarkUrls.reservationId(first))
        .isEqualTo(BookmarkUrls.reservationId(second));
  }

  @Test
  void rejectsUrlsThatCannotBePublicBookmarks() {
    assertThatThrownBy(() -> BookmarkUrls.normalize("example.com/docs"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("URL must be an absolute HTTP or HTTPS URL");

    assertThatThrownBy(() -> BookmarkUrls.normalize("ftp://example.com/file"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("URL must be an absolute HTTP or HTTPS URL");

    assertThatThrownBy(() -> BookmarkUrls.normalize("https://user:secret@example.com"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("URL must not contain user information");
  }
}
