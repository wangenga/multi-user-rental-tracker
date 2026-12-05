package com.rentaltracker.logging;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.rentaltracker.logging.AppLogger.Level;

class StructuredLoggerTest {

    static final Instant AT = Instant.parse("2026-03-15T02:14:08Z");
    static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    @TempDir Path tmp;

    // ---------- the line format ----------

    @Test
    void writesTheThreeExampleLinesFromTheBrief() {
        assertEquals("2026-03-15T02:14:08Z | INFO  | rental.created    | rental_id=42 item_id=7 renter_id=3",
                StructuredLogger.format(AT, Level.INFO, LogEvents.RENTAL_CREATED,
                        "rental_id", 42, "item_id", 7, "renter_id", 3));
        assertEquals("2026-03-15T02:14:33Z | WARN  | validation.failed | entity=Item field=cost reason=negative",
                StructuredLogger.format(Instant.parse("2026-03-15T02:14:33Z"), Level.WARN,
                        LogEvents.VALIDATION_FAILED, "entity", "Item", "field", "cost", "reason", "negative"));
        assertEquals("2026-03-15T02:14:38Z | ERROR | db.query          | op=rental.create error=constraint_violation",
                StructuredLogger.format(Instant.parse("2026-03-15T02:14:38Z"), Level.ERROR,
                        LogEvents.DB_ERROR, "op", "rental.create", "error", "constraint_violation"));
    }

    @Test
    void theTimeIsUtcAndCutToTheSecond() {
        Instant withNanos = Instant.parse("2026-03-15T02:14:08.987654321Z");

        assertTrue(StructuredLogger.format(withNanos, Level.INFO, "x", "k", 1)
                .startsWith("2026-03-15T02:14:08Z | "));
    }

    @Test
    void anEntryWithNoFieldsEndsAfterTheEvent() {
        assertEquals("2026-03-15T02:14:08Z | INFO  | db.closed",
                StructuredLogger.format(AT, Level.INFO, LogEvents.DB_CLOSED));
    }

    @Test
    void valuesThatWouldBreakTheLineAreQuotedAndEscaped() {
        String line = StructuredLogger.format(AT, Level.ERROR, LogEvents.DB_ERROR,
                "detail", "UNIQUE failed | cause: \"x\"\nnext",
                "path", "C:\\data\\my db.db",
                "empty", "",
                "eq", "a=b",
                "pipe", "a|b",
                "quote", "say\"hi",
                "none", null);

        assertTrue(line.endsWith(" | detail=\"UNIQUE failed | cause: \\\"x\\\"\\nnext\""
                + " path=\"C:\\\\data\\\\my db.db\" empty=\"\" eq=\"a=b\" pipe=\"a|b\" quote=\"say\\\"hi\""
                + " none=null"), line);
        assertEquals(1, line.lines().count(), "one entry is always one line");
    }

    @Test
    void aKeyWithoutAValueIsStillWritten() {
        assertTrue(StructuredLogger.format(AT, Level.WARN, "x", "a", 1, "dangling")
                .endsWith("| a=1 dangling=\"\""));
    }

    @Test
    void anyFieldNamedLikeAPasswordIsRedacted() {
        String line = StructuredLogger.format(AT, Level.WARN, "x",
                "password", "hunter22", "new_Password", "$2b$12$abc", "user_id", 4);

        assertFalse(line.contains("hunter22"), line);
        assertFalse(line.contains("$2b$12$abc"), line);
        assertTrue(line.endsWith("password=[redacted] new_Password=[redacted] user_id=4"), line);
    }

    // ---------- where entries go ----------

    @Test
    void logWritesOneLineStampedWithTheClock() {
        StringWriter sink = new StringWriter();
        StructuredLogger logger = new StructuredLogger(new PrintWriter(sink), CLOCK, true);

        logger.info(LogEvents.ITEM_LISTED, "item_id", 7, "owner_id", 1);
        logger.warn(LogEvents.RULE_VIOLATION, "action", "rent");

        assertEquals(List.of(
                "2026-03-15T02:14:08Z | INFO  | item.listed       | item_id=7 owner_id=1",
                "2026-03-15T02:14:08Z | WARN  | rule.violated     | action=rent"), sink.toString().lines().toList());
    }

    @Test
    void openCreatesTheFolderAndAppendsToAnExistingFile() throws IOException {
        Path file = tmp.resolve("new/folder/app.log");

        try (StructuredLogger first = StructuredLogger.open(file, CLOCK, System.err)) {
            first.info(LogEvents.DB_OPENED, "path", "a.db");
        }
        try (StructuredLogger second = StructuredLogger.open(file, CLOCK, System.err)) {
            second.info(LogEvents.DB_CLOSED, "path", "a.db");
        }

        List<String> lines = Files.readAllLines(file);
        assertEquals(2, lines.size(), "reopening must not wipe earlier entries");
        assertTrue(lines.get(0).contains("| db.opened "));
        assertTrue(lines.get(1).contains("| db.closed "));
    }

    @Test
    void entriesReachTheFileBeforeTheLoggerIsClosed() throws IOException {
        Path file = tmp.resolve("app.log");

        try (StructuredLogger logger = StructuredLogger.open(file, CLOCK, System.err)) {
            logger.error(LogEvents.UNEXPECTED, "op", "x");

            assertEquals(1, Files.readAllLines(file).size(), "if the app dies now, the entry is already on disk");
        }
    }

    @Test
    void whenTheFileCannotBeOpenedEntriesGoToTheFallbackAndSayWhy() throws IOException {
        Path blocker = tmp.resolve("blocker");
        Files.writeString(blocker, "a file where the log folder should be");
        ByteArrayOutputStream fallback = new ByteArrayOutputStream();
        CloseTrackingStream stream = new CloseTrackingStream(fallback);

        try (StructuredLogger logger = StructuredLogger.open(blocker.resolve("app.log"), CLOCK, stream)) {
            logger.info(LogEvents.DB_OPENED, "path", "a.db");
        }

        List<String> lines = fallback.toString(StandardCharsets.UTF_8).lines().toList();
        assertEquals(2, lines.size(), lines.toString());
        assertTrue(lines.get(0).startsWith("2026-03-15T02:14:08Z | WARN  | log.unavailable   | path="), lines.get(0));
        assertTrue(lines.get(1).contains("| db.opened "), lines.get(1));
        assertFalse(stream.closed, "closing the logger must not close a stream it doesn't own, such as System.err");
    }

    private static final class CloseTrackingStream extends PrintStream {
        boolean closed;

        CloseTrackingStream(ByteArrayOutputStream out) {
            super(out, true, StandardCharsets.UTF_8);
        }

        @Override
        public void close() {
            closed = true;
            super.close();
        }
    }
}
