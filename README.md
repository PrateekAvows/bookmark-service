# Bookmark Service

A small Java service for saving, archiving, and unarchiving bookmarks, built
with Akka SDK 3.4.6. A workflow reserves each normalized URL before the
event-sourced bookmark is created, so two bookmark IDs cannot claim the same
URL. A View provides the active bookmark list, and a Consumer writes audit
entries to the application log.

See [WORKFLOW-IMPLEMENTATION.md](WORKFLOW-IMPLEMENTATION.md) for the workflow
design, implementation decisions, and test strategy.

## Requirements

- Java 21
- Maven 3.9 or newer

Docker is only needed when building the container image.

## Run locally

```bash
mvn compile exec:java
```

The API listens on `http://127.0.0.1:9300`.

## API

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/bookmarks/{id}` | Start bookmark creation |
| `GET` | `/bookmarks/{id}/creation` | Read creation workflow status |
| `GET` | `/bookmarks/{id}` | Get a bookmark |
| `GET` | `/bookmarks` | List active bookmarks |
| `POST` | `/bookmarks/{id}/archive` | Archive a bookmark |
| `POST` | `/bookmarks/{id}/unarchive` | Unarchive a bookmark |

## Example

```bash
BASE=http://127.0.0.1:9300
ID="bookmark-$(date +%s)"

curl -i -X POST "$BASE/bookmarks/$ID" \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://akka.io","title":"Akka"}'

for attempt in $(seq 1 30); do
  BODY=$(curl -s "$BASE/bookmarks/$ID/creation")
  printf '%s\n' "$BODY"
  printf '%s' "$BODY" | grep -Eq '"status":"(COMPLETED|FAILED)"' && break
  sleep 1
done

printf '%s' "$BODY" | grep -q '"status":"COMPLETED"' || exit 1

curl -i "$BASE/bookmarks/$ID"
curl -i "$BASE/bookmarks"
curl -i -X POST "$BASE/bookmarks/$ID/archive"
curl -i -X POST "$BASE/bookmarks/$ID/unarchive"
```

The create request starts an asynchronous workflow. Poll the creation endpoint
until its `status` is `COMPLETED` or `FAILED` before reading the bookmark. The
list endpoint is backed by an asynchronous View, so it can take another moment
to reflect an add, archive, or unarchive event.

## Build

Compile and verify the project:

```bash
mvn clean verify
```

`verify` runs both the fast component tests and the full workflow integration
tests. The integration tests start a local Akka runtime on an available port.

Build the local container image with Docker running:

```bash
mvn clean install
```

## Security

This sample has no authentication and allows Internet access when its Akka route
is exposed. Add an appropriate access policy before storing private bookmark
data or using it outside a demo environment.
