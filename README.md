# Rental Tracker

A multi-user CLI app for lending and renting items on one shared machine (a tool library, a maker space, an office supply room), backed by SQLite. Everyone registers an account, lists what they're lending, and rents what other people have listed.

## Requirements

- JDK 21+
- Maven 3.6+

## Running the app

```bash
mvn clean package
mvn -q exec:java
```

This compiles if needed and starts the app with the default database `data/multiUser.db`. The folder, the file and its tables are created on first run. Database files are ignored by git.

```bash
mvn -q exec:java -Dexec.args="data/other.db"
```

Everything after `-Dexec.args=` is passed to `main`, and the first argument is the database path. A new file name gives you a clean, empty database.

## Running with Docker

You only need Docker: the image builds the app itself, so there's no Java or Maven to install.

```bash
docker build -t rental-tracker .
docker run -it -v rental-tracker-data:/app/data rental-tracker
```

- `-it` gives the app your terminal, so you can type at its prompts.
- `-v rental-tracker-data:/app/data` mounts a named volume on `/app/data`. The database (`multiUser.db`) and the log (`rental-tracker.log`) live there, not inside the container. Stopping, removing, rebuilding or upgrading the container keeps the data, as long as you run it with the same volume name.
- Without `-v`, Docker gives every new container a new, empty anonymous volume, so the next `docker run` starts from scratch.

To start with the sample data (four users, password `password123`, see [Sample data](#sample-data)):

```bash
docker run -it -e SEED_SAMPLE_DATA=true -v rental-tracker-data:/app/data rental-tracker
```

The sample data is only copied in when the volume has no database yet. An existing database is never overwritten, so leaving the flag on is safe. To start over, remove the volume: `docker volume rm rental-tracker-data`.

Other useful commands:

```bash
# the last 20 log entries
docker run --rm -v rental-tracker-data:/app/data --entrypoint tail rental-tracker -n 20 /app/data/rental-tracker.log

# show rental times in your time zone instead of UTC
docker run -it -e TZ=Europe/Tallinn -v rental-tracker-data:/app/data rental-tracker

# keep the data in a folder on your machine instead of a named volume
docker run -it --user "$(id -u):$(id -g)" -v "$PWD/data:/app/data" rental-tracker
```

The app runs as an unprivileged user inside the container. When you mount a host folder, `--user` lets that user write to it. A named volume doesn't need this.

To see the data survive a restart, register and list an item, choose Exit, then run the same `docker run` command again and log back in. You can also keep one container and restart it:

```bash
docker run -it --name rental-tracker -v rental-tracker-data:/app/data rental-tracker
docker start -ai rental-tracker
```

## Using it

On launch the app asks whether you have an account:

```
=== Rental tracker ===
Do you have an account?
1) Log in
2) Register
```

- **Register** asks for a username (3-50 characters: letters, digits and `_`, stored in lowercase) and a password (at least 8 characters). The password is stored as a bcrypt hash, never as plain text. A new account is logged straight in.
- **Log in** checks the username and password. A wrong pair gets the same readable message whether the username exists or not.

Once you're in:

```
=== Rental tracker ===
1) List an item
2) View my inventory
3) Browse listings
4) Confirm a return
5) Exit
```

- **List an item**: name, description and cost per day. The item is yours automatically.
- **View my inventory**: your items, with an option to delist or relist each one.
- **Browse listings**: every available item that isn't yours. Pick one to see its details and rent it for a number of days, with you as the renter.
- **Confirm a return**: active rentals on your items, due date first. Confirming makes the item available again, unless you delisted it while it was out.
- **Exit** logs you out and closes the app. The next launch starts back at the login prompt.

Every list shows five rows per page, with next and previous page options and a way back to the menu.

## Sample data

`sample-data.sql` adds four users who list and rent from each other:

| User | Password | Items | Their items currently rented out |
|---|---|---|---|
| liisa | password123 | 14 (6 available, 6 rented, 2 unlisted) | 6 |
| meelis | password123 | 4 (2 available, 1 rented, 1 unlisted) | 1 |
| marili | password123 | 3 (2 available, 1 rented) | 1 |
| siim | password123 | 3 (2 available, 1 rented) | 1 |

Run the app once to create the tables (choose nothing and close it with Ctrl+D), then load the file:

```bash
mvn -q exec:java < /dev/null
sqlite3 data/multiUser.db < sample-data.sql
```

To start over, delete `data/multiUser.db`, run the app once, and load the file again. If you registered your own account before loading it, your row is kept and the sample user with the same id is skipped, so you take over that user's items.

## Logging

The app writes a structured log to `rental-tracker.log` in the same folder as the database (`data/rental-tracker.log` by default). Each run appends to it. Log files are ignored by git.

One entry per line: a UTC timestamp, the level, the event, and context fields.

```
2026-03-15T02:14:08Z | INFO  | rental.created    | rental_id=42 item_id=7 renter_id=3
2026-03-15T02:14:33Z | WARN  | validation.failed | entity=Item field=cost reason=negative
2026-03-15T02:14:38Z | ERROR | db.query          | op=list_item error=constraint_violation type=UNIQUE detail=...
```

| Level | Events |
|---|---|
| INFO | `db.opened`, `db.closed`, `auth.registered`, `auth.login`, `auth.logout`, `item.listed`, `rental.created`, `rental.returned` |
| WARN | `validation.failed`, `rule.violated`, `ownership.denied`, `record.missing`, `auth.login_failed`, `log.unavailable` |
| ERROR | `db.open_failed`, `db.query`, `app.unexpected` |

Passwords are never logged, in plain text or hashed. As a safety net, the logger also writes any field whose name contains "password" as `[redacted]`.

If the log file can't be opened, entries go to stderr instead, and the first entry says why.

### What the user sees versus what is logged

- A rejected input or a broken rule (a negative cost, renting your own item, relisting an item that's still out) is refused by the service that detects it. That service logs it at WARN with structured fields. The user sees the exception's own short message, such as `Rental duration must be at least 1 day`.
- A database failure or an unexpected bug reaches `ErrorHandler`. It logs the operation and the full detail at ERROR, and shows the user a fixed, plain message. The user never sees an SQLite error code or a stack trace. Both kinds of failure are recoverable: the user goes back to the menu.
- A database that won't open at startup isn't recoverable. The detail is logged, the user gets one line, and the app exits.

## Tests and coverage

- `mvn clean test` runs the tests and writes the JaCoCo report to `docs/coverage/` (open `index.html`). The report is regenerated on every run and is not committed.
- `mvn verify -Pcoverage-check` also fails the build if line coverage drops below 96%. The suite currently covers 100% of lines.

Each test that touches the database gets its own new SQLite file, so tests are isolated and pass in any order.

## Design docs

- `erd.md`: the ER diagram of all three tables, with columns, types, constraints and relationships.

## Container files

- `Dockerfile`: stage 1 compiles the app with Maven and builds the sample database (the app creates the tables, then `sample-data.sql` fills them, so a sample file that no longer fits the schema fails the build). Stage 2 is just a Java 21 runtime, the app and its libraries. It runs as a non-root user and declares `/app/data` as a volume.
- `docker-entrypoint.sh`: loads the sample database when `SEED_SAMPLE_DATA=true` and the volume is empty, then starts the app on `$DB_PATH` (`/app/data/multiUser.db`).
- `.dockerignore`: keeps local databases, logs, build output and reports out of the image.

## Layers

transport -> service -> repository -> infrastructure, with `domain` shared by all. `logging` and `security` sit beside them and are used where needed.

- **transport**: console screens. Each screen holds a service, never a repository.
- **service**: business rules. This is where ownership is checked (`Ownership.requireOwner` compares the item's `owner_id` with the logged-in user), where input is validated (one validator per entity in `service/validation`), and where refusals are logged (`Refusals`).
- **repository**: SQL only. It translates `SQLException`s into `RepositoryException` subtypes, such as `ConstraintViolationException` and `NotFoundException`.
- **infrastructure**: the database connection and the schema.

### Transport layer layout

```
transport/
├── Prompter            all console input and output goes through this
├── PaginatedList       pure paging logic: no input, no output
├── ListMenu            a paged pick-list: five rows, next, previous, back to menu
├── Display             small formatting helpers for rows and times
├── ErrorHandler        decides what the user sees and what goes to the log
├── MainMenu            log in, then the loop: show menu, run a screen, repeat until exit
└── screens/
    ├── StartupScreen          log in or register
    ├── ListItemScreen         3 prompts: name, description, cost per day
    ├── InventoryScreen        paged list of your items, then detail with delist/relist
    ├── BrowseListingScreen    paged list of other users' available items, then detail, then rent for N days
    └── ConfirmReturnScreen    paged list of active rentals on your items, then detail, then confirm
```

#### What each piece owns
- `Prompter` is the only class that touches `System.in` and `System.out`. It reads a line, reads an integer (asking again on bad input), asks for a non-blank string, and prints. Everything else goes through it, so tests can feed it scripted input.
- `PaginatedList` takes a list and a page size of 5. It answers "which rows are on this page", "is there a next page" and "is there a previous page". It has no console code, so it can be tested exhaustively with plain unit tests.
- Screens hold a service (never a repository) and a `Prompter`. Each has one `run()` method. A screen shows what it needs, handles the user's choice, and returns to its caller. A screen may catch an expected refusal itself to show the message and stay where it is.
- `MainMenu` owns the loop. Anything that escapes a screen goes to `ErrorHandler`, and the user lands back on the menu.

## Workflow

- Branch per change (for example `feature/logger`), small focused commits, imperative messages.
- Every PR needs a review from someone else before it is merged.
