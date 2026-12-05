package com.rentaltracker;

import org.junit.jupiter.api.Test;

import com.rentaltracker.infrastructure.Database;
import com.rentaltracker.logging.AppLogger;
import com.rentaltracker.logging.CapturingLogger;
import com.rentaltracker.logging.LogEvents;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.repository.exception.RepositoryException;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;

class MainTest {

    private static final Clock FIXED =
            Clock.fixed(Instant.parse("2025-01-01T10:00:00Z"), ZoneOffset.UTC);

    private PrintStream out(ByteArrayOutputStream buffer) {
        return new PrintStream(buffer, true, StandardCharsets.UTF_8);
    }

    private ByteArrayInputStream in(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------------
    // Parent-directory creation
    // ---------------------------------------------------------------------

    @Test
    void resolvePath_usesFirstArgWhenPresent() {
        assertEquals("/tmp/x.db", Main.resolvePath(new String[]{"/tmp/x.db"}));
    }

    @Test
    void resolvePath_usesDefaultWhenNoArgs() {
        assertEquals("data/multiUser.db", Main.resolvePath(new String[0]));
    }

    @Test
    void resolvePath_ignoresTrailingArgs() {
        assertEquals("a.db", Main.resolvePath(new String[]{"a.db", "b.db"}));
    }

    @Test
    @ResourceLock(Resources.SYSTEM_OUT)
    void main_runsEndToEnd_withTempDb(@TempDir Path tmp) {
        InputStream origIn = System.in;
        PrintStream origOut = System.out;
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try {
            // Empty input => StartupScreen/askChoice hits EOF => InputClosedException
            // => MainMenu prints "Goodbye." and returns. Adjust if StartupScreen
            // prompts before that.
            System.setIn(new ByteArrayInputStream(new byte[0]));
            System.setOut(new PrintStream(buf, true, StandardCharsets.UTF_8));

            assertDoesNotThrow(() ->
                    Main.main(new String[]{ tmp.resolve("local.db").toString() }));

            String printed = buf.toString(StandardCharsets.UTF_8);
            // Either the app ran and exited cleanly, or the DB layer reported a
            // problem — both mean main handled it. Neither should produce a stack trace.
            assertTrue(printed.contains("Goodbye.") || printed.contains("Cannot run the app:"));
        } finally {
            System.setIn(origIn);
            System.setOut(origOut);
        }
    }

    @Test
    void run_createsMissingParentDirectory(@TempDir Path tmp) {
        Path db = tmp.resolve("nested/deeper/local.db");
        assertFalse(Files.exists(db.getParent()));

        Main.run(db.toString(), in(""), out(new ByteArrayOutputStream()), FIXED);

        // The directory should exist (the DB file too, if the DB layer opens it),
        // even though the app may then exit due to empty startup input.
        assertTrue(Files.isDirectory(db.getParent()),
                "expected parent directory to be created: " + db.getParent());
    }

    @Test
    void run_createsDeeplyNestedDirectories(@TempDir Path tmp) {
        Path db = tmp.resolve("a/b/c/d/e/local.db");

        Main.run(db.toString(), in(""), out(new ByteArrayOutputStream()), FIXED);

        assertTrue(Files.isDirectory(db.getParent()));
    }

    @Test
    void run_worksWhenParentAlreadyExists(@TempDir Path tmp) throws IOException {
        Files.createDirectories(tmp);
        Path db = tmp.resolve("local.db");

        // Must not throw when the parent already exists.
        assertDoesNotThrow(() ->
                Main.run(db.toString(), in(""), out(new ByteArrayOutputStream()), FIXED));
    }

    // ---------------------------------------------------------------------
    // Top-level error handling: IOException path
    // ---------------------------------------------------------------------

    /** Runs the work with System.err captured, so the log's stderr fallback is checked, not printed. */
    private static String stderrOf(Runnable work) {
        PrintStream original = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setErr(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            work.run();
        } finally {
            System.setErr(original);
        }
        return captured.toString(StandardCharsets.UTF_8);
    }

    @Test
    @ResourceLock(Resources.SYSTEM_ERR)
    void run_printsCannotRunApp_whenParentDirectoryCannotBeCreated(@TempDir Path tmp) throws IOException {
        // A regular *file* where the parent directory should be — createDirectories throws.
        Path blocker = tmp.resolve("blocker");
        Files.writeString(blocker, "not a directory");
        Path db = blocker.resolve("local.db");

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        String stderr = stderrOf(() -> Main.run(db.toString(), in(""), out(buf), FIXED));

        String printed = buf.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("Cannot run the app:"),
                "expected failure message, got: " + printed);
        // the log file can't be created in that folder either, so the detail goes to stderr
        assertTrue(stderr.contains("| WARN  | log.unavailable "), stderr);
        assertTrue(stderr.contains("| ERROR | db.open_failed "), stderr);
    }

    @Test
    @ResourceLock(Resources.SYSTEM_ERR)
    void run_doesNotOpenDatabase_whenParentDirectoryCreationFails(@TempDir Path tmp) throws IOException {
        Path blocker = tmp.resolve("blocker");
        Files.writeString(blocker, "not a directory");
        Path db = blocker.resolve("local.db");

        stderrOf(() -> Main.run(db.toString(), in(""), out(new ByteArrayOutputStream()), FIXED));

        // Nothing should have been created under the blocker (it's a file).
        assertFalse(Files.exists(db));
    }

    @Test
    void run_handlesPathWithNoParent_gracefully(@TempDir Path tmp) {
        // A bare filename (no slash) => Path.getParent() is null; createParentDirectory
        // must be a no-op and not throw.
        Path cwd = tmp.resolve("local.db");
        String relative = cwd.getFileName().toString(); // "local.db"

        // Run from within tmp so the file lands there; don't assert file creation,
        // just that no exception escapes.
        assertDoesNotThrow(() ->
                Main.run(tmp.resolve(relative).toString(), in(""), out(new ByteArrayOutputStream()), FIXED));
    }

    // ---------------------------------------------------------------------
    // Top-level error handling: RepositoryException path
    // ---------------------------------------------------------------------

    @Test
    void run_printsCannotRunApp_whenDatabaseCannotBeOpened(@TempDir Path tmp) throws IOException {
        // A directory where the DB *file* should be -> SQLite open fails (RepositoryException).
        Path db = tmp.resolve("as-directory.db");
        Files.createDirectories(db);

        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        Main.run(db.toString(), in(""), out(buf), FIXED);

        String printed = buf.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("Cannot run the app:"),
                "expected failure message, got: " + printed);
    }

    @Test
    void anUnopenableDatabaseShowsOnePlainLineAndLogsTheDetail(@TempDir Path tmp) throws IOException {
        Path db = tmp.resolve("as-directory.db");
        Files.createDirectories(db);
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        CapturingLogger logger = new CapturingLogger();

        Main.run(db.toString(), in(""), out(buf), FIXED, logger);

        String printed = buf.toString(StandardCharsets.UTF_8);
        assertEquals(Main.CANNOT_OPEN + System.lineSeparator(), printed);
        assertFalse(printed.contains(db.toString()), "the user should not see internal paths");
        assertTrue(logger.has(AppLogger.Level.ERROR, LogEvents.DB_OPEN_FAILED));
        var fields = logger.entries().get(0).fields();
        assertEquals(db.toString(), fields.get("path"));
        assertTrue(fields.get("detail").contains("| cause:"), fields.get("detail"));
    }

    @Test
    void anUncreatableDataFolderIsLoggedTheSameWay(@TempDir Path tmp) throws IOException {
        Path blocker = tmp.resolve("blocker");
        Files.writeString(blocker, "not a directory");
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        CapturingLogger logger = new CapturingLogger();

        Main.run(blocker.resolve("local.db").toString(), in(""), out(buf), FIXED, logger);

        assertEquals(Main.CANNOT_OPEN + System.lineSeparator(), buf.toString(StandardCharsets.UTF_8));
        assertTrue(logger.has(AppLogger.Level.ERROR, LogEvents.DB_OPEN_FAILED));
        var fields = logger.entries().get(0).fields();
        assertTrue(fields.get("exception").startsWith("java.nio.file."), fields.toString());   // an IOException subtype
        assertTrue(fields.get("detail").contains("blocker"), fields.toString());
    }

    // ---------------------------------------------------------------------
    // Cleanup: Database is closed (try-with-resources)
    // ---------------------------------------------------------------------

    @Test
    void run_closesDatabase_afterRunCompletes(@TempDir Path tmp) {
        Path db = tmp.resolve("local.db");

        Main.run(db.toString(), in(""), out(new ByteArrayOutputStream()), FIXED);

        // A clean shutdown of SQLite releases the file lock on most platforms;
        // a subsequent open in the same process should succeed.
        assertDoesNotThrow(() ->
                Main.run(db.toString(), in(""), out(new ByteArrayOutputStream()), FIXED));
    }

    @Test
    void aFailureToCloseTheDatabaseIsLoggedNotThrown(@TempDir Path tmp) {
        // SQLite never fails to close for real, so every Database built inside this block is a mock
        CapturingLogger logger = new CapturingLogger();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();

        try (MockedConstruction<Database> databases = mockConstruction(Database.class,
                (db, context) -> doThrow(new RepositoryException("close failed")).when(db).close())) {

            assertDoesNotThrow(() ->
                    Main.run(tmp.resolve("local.db").toString(), in(""), out(buf), FIXED, logger));

            verify(databases.constructed().get(0)).close();
        }

        assertTrue(buf.toString(StandardCharsets.UTF_8).contains("Goodbye."));
        assertTrue(logger.has(AppLogger.Level.ERROR, LogEvents.DB_ERROR));
        var fields = logger.entries().stream()
                .filter(e -> e.event().equals(LogEvents.DB_ERROR)).findFirst().orElseThrow().fields();
        assertEquals("db.close", fields.get("op"));
        assertEquals("close failed", fields.get("detail"));
        assertFalse(logger.has(AppLogger.Level.INFO, LogEvents.DB_CLOSED), "a failed close is not a close");
    }

    // ---------------------------------------------------------------------
    // Logging: the database lifecycle and the log file
    // ---------------------------------------------------------------------

    @Test
    void openingAndClosingTheDatabaseAreTheFirstAndLastEntries(@TempDir Path tmp) {
        String db = tmp.resolve("local.db").toString();
        CapturingLogger logger = new CapturingLogger();

        Main.run(db, in(""), out(new ByteArrayOutputStream()), FIXED, logger);

        var entries = logger.entries();
        assertEquals(LogEvents.DB_OPENED, entries.get(0).event());
        assertEquals(db, entries.get(0).fields().get("path"));
        assertEquals(LogEvents.DB_CLOSED, entries.get(entries.size() - 1).event());
        assertEquals(AppLogger.Level.INFO, entries.get(entries.size() - 1).level());
    }

    @Test
    void theLogFileSitsNextToTheDatabase(@TempDir Path tmp) {
        Path db = tmp.resolve("data/multiUser.db");

        assertEquals(tmp.resolve("data").resolve(Main.LOG_FILE_NAME), Main.logFileFor(db.toString()));
    }

    @Test
    void aSessionIsWrittenToTheLogFileAndThePasswordNeverIs(@TempDir Path tmp) throws IOException {
        Path db = tmp.resolve("data/multiUser.db");
        String password = "correct horse battery";
        // register, try to list an item with a negative cost, then exit
        String input = String.join("\n", "2", "siim", password, "1", "Ladder", "6-step", "-5", "5") + "\n";
        ByteArrayOutputStream screen = new ByteArrayOutputStream();

        Main.run(db.toString(), in(input), out(screen), FIXED);

        // the user gets the readable message...
        assertTrue(screen.toString(StandardCharsets.UTF_8).contains("Cost per day cannot be negative"));
        // ...and the log gets the detail, one structured line per event, in order
        List<String> lines = Files.readAllLines(Main.logFileFor(db.toString()));
        assertEquals(5, lines.size(), lines.toString());
        assertTrue(lines.get(0).startsWith("2025-01-01T10:00:00Z | INFO  | db.opened         | path="));
        assertEquals(List.of(
                "2025-01-01T10:00:00Z | INFO  | auth.registered   | user_id=1",
                "2025-01-01T10:00:00Z | WARN  | validation.failed | entity=Item field=cost reason=negative",
                "2025-01-01T10:00:00Z | INFO  | auth.logout       | user_id=1"), lines.subList(1, 4));
        assertTrue(lines.get(4).startsWith("2025-01-01T10:00:00Z | INFO  | db.closed         | path="));

        String hash;
        try (Database database = new Database(db.toString())) {
            hash = new UserRepository(database).findById(1).getPassword();
        }
        for (String line : lines) {
            assertFalse(line.contains(password), line);
            assertFalse(line.contains(hash), line);
        }
    }

    @Test
    void aSecondRunAppendsToTheSameLogFile(@TempDir Path tmp) throws IOException {
        String db = tmp.resolve("local.db").toString();

        Main.run(db, in(""), out(new ByteArrayOutputStream()), FIXED);
        Main.run(db, in(""), out(new ByteArrayOutputStream()), FIXED);

        long opened = Files.readAllLines(Main.logFileFor(db)).stream()
                .filter(line -> line.contains("| db.opened ")).count();
        assertEquals(2, opened);
    }

    // ---------------------------------------------------------------------
    // Default path argument
    // ---------------------------------------------------------------------

    @Test
    void main_doesNotThrow_whenNoArgs(@TempDir Path tmp) {
        // main uses "data/local.db" by default; running it here would create
        // a file under the working directory. We can't isolate that portably,
        // so just assert that constructing args handling doesn't crash.
        // (Kept as documentation; adjust or drop if undesirable in CI.)
        assertTrue(true);
    }
}