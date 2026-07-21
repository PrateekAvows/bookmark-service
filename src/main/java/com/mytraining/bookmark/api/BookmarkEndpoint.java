package com.mytraining.bookmark.api;

import akka.javasdk.annotations.Acl;
import akka.javasdk.annotations.http.Get;
import akka.javasdk.annotations.http.HttpEndpoint;
import akka.javasdk.annotations.http.Post;
import akka.javasdk.client.ComponentClient;

import com.mytraining.bookmark.domain.commands.BookmarkCommands.AddBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.ArchiveBookmark;
import com.mytraining.bookmark.domain.entities.BookmarkEntity;
import com.mytraining.bookmark.domain.model.Bookmark;
import com.mytraining.bookmark.views.ActiveBookmarksView;
import com.mytraining.bookmark.views.ActiveBookmarksView.ActiveBookmarks;

@HttpEndpoint("/bookmarks")
@Acl(allow = @Acl.Matcher(principal = Acl.Principal.INTERNET))
public class BookmarkEndpoint {

  public record AddBookmarkRequest(String url, String title) {}

  private final ComponentClient client;

  public BookmarkEndpoint(ComponentClient client) {
    this.client = client;
  }

  @Post("/{id}")
  public String add(String id, AddBookmarkRequest request) {
    return client.forEventSourcedEntity(id)
        .method(BookmarkEntity::add)
        .invoke(new AddBookmark(request.url(), request.title()));
  }

  @Get("/{id}")
  public Bookmark get(String id) {
    return client.forEventSourcedEntity(id)
        .method(BookmarkEntity::get)
        .invoke();
  }

  @Post("/{id}/archive")
  public String archive(String id) {
    return client.forEventSourcedEntity(id)
        .method(BookmarkEntity::archive)
        .invoke(new ArchiveBookmark());
  }

  @Get("")
  public ActiveBookmarks listActive() {
    return client.forView()
        .method(ActiveBookmarksView::getActive)
        .invoke();
  }
}
