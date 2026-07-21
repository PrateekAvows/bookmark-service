# Bookmark Service

A small Java service for saving and archiving bookmarks, built with Akka SDK
3.4.6. Each bookmark is an event-sourced entity. A View provides the active
bookmark list, and a Consumer writes audit entries to the application log.

## Requirements

- Java 21
- Maven 3.9 or newer

Docker is only needed when building the container image.

## Run locally

```bash
mvn compile exec:java
```

The API listens on `http://127.0.0.1:9100`.

## API

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/bookmarks/{id}` | Add a bookmark |
| `GET` | `/bookmarks/{id}` | Get a bookmark |
| `GET` | `/bookmarks` | List active bookmarks |
| `POST` | `/bookmarks/{id}/archive` | Archive a bookmark |

## Example

```bash
BASE=http://127.0.0.1:9100
ID="bookmark-$(date +%s)"

curl -i -X POST "$BASE/bookmarks/$ID" \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://akka.io","title":"Akka"}'

curl -i "$BASE/bookmarks/$ID"
curl -i "$BASE/bookmarks"
curl -i -X POST "$BASE/bookmarks/$ID/archive"
```

The list endpoint is backed by an asynchronous View, so it may take a moment to
reflect a newly added or archived bookmark.

## Build

Compile and verify the project:

```bash
mvn clean verify
```

Build the local container image with Docker running:

```bash
mvn clean install
```

## Security

This sample has no authentication and allows Internet access when its Akka route
is exposed. Add an appropriate access policy before storing private bookmark
data or using it outside a demo environment.
