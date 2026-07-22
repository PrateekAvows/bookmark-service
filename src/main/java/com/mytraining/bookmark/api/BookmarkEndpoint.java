package com.mytraining.bookmark.api;

import akka.javasdk.annotations.Acl;
import akka.javasdk.annotations.http.Get;
import akka.javasdk.annotations.http.HttpEndpoint;
import akka.javasdk.annotations.http.Post;
import akka.javasdk.client.ComponentClient;

import com.mytraining.bookmark.domain.commands.BookmarkCommands.ArchiveBookmark;
import com.mytraining.bookmark.domain.commands.BookmarkCommands.UnarchiveBookmark;
import com.mytraining.bookmark.domain.entities.BookmarkEntity;
import com.mytraining.bookmark.domain.model.Bookmark;
import com.mytraining.bookmark.domain.workflows.BookmarkCreationWorkflow;
import com.mytraining.bookmark.domain.workflows.BookmarkCreationWorkflow.StartBookmark;
import com.mytraining.bookmark.domain.workflows.BookmarkCreationWorkflow.State;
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
    return client.forWorkflow(id)
        .method(BookmarkCreationWorkflow::start)
        .invoke(new StartBookmark(request.url(), request.title()));
  }

  @Get("/{id}")
  public Bookmark get(String id) {
    return client.forEventSourcedEntity(id)
        .method(BookmarkEntity::get)
        .invoke();
  }

  @Get("/{id}/creation")
  public State getCreation(String id) {
    return client.forWorkflow(id)
        .method(BookmarkCreationWorkflow::get)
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

  @Post("/{id}/unarchive")
  public String unarchive(String id) {
    return client.forEventSourcedEntity(id)
        .method(BookmarkEntity::unarchive)
        .invoke(new UnarchiveBookmark());
  }
}
