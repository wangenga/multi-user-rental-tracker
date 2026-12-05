package com.rentaltracker.logging;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Writes one line per entry, in the same format from every layer:
 *
 *   2026-03-15T02:14:08Z | INFO  | rental.created    | rental_id=42 item_id=7 renter_id=3
 *
 * The time is UTC to the second. A value with spaces, quotes, '=' or '|' in it is quoted,
 * so each line can still be split back into its fields. A field whose key mentions a password
 * is written as [redacted], as a safety net: callers never pass one in the first place.
 */
public final class StructuredLogger implements AppLogger, AutoCloseable {

    static final String REDACTED = "[redacted]";

    private final PrintWriter out;
    private final Clock clock;
    private final boolean ownsOutput;

    StructuredLogger(PrintWriter out, Clock clock, boolean ownsOutput) {
        this.out = out;
        this.clock = clock;
        this.ownsOutput = ownsOutput;
    }

    /**
     * Appends to the log file, creating it and its folder if needed. If the file can't be
     * opened, entries go to the fallback stream instead (the first one says why), so the
     * app still runs and nothing is lost.
     */
    public static StructuredLogger open(Path file, Clock clock, PrintStream fallback) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            PrintWriter writer = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND));
            return new StructuredLogger(writer, clock, true);
        } catch (IOException e) {
            StructuredLogger logger = new StructuredLogger(
                    new PrintWriter(new OutputStreamWriter(fallback, StandardCharsets.UTF_8)), clock, false);
            logger.warn(LogEvents.LOG_FILE_UNAVAILABLE, "path", file, "detail", e.toString());
            return logger;
        }
    }

    @Override
    public synchronized void log(Level level, String event, Object... fields) {
        out.println(format(Instant.now(clock), level, event, fields));
        out.flush();   // a crash must not lose the entries that explain it
    }

    /** Closes the log file. A fallback stream such as System.err is only flushed, never closed. */
    @Override
    public synchronized void close() {
        if (ownsOutput) {
            out.close();
        } else {
            out.flush();
        }
    }

    static String format(Instant at, Level level, String event, Object... fields) {
        StringBuilder line = new StringBuilder()
                .append(DateTimeFormatter.ISO_INSTANT.format(at.truncatedTo(ChronoUnit.SECONDS)))
                .append(" | ").append(String.format("%-5s", level))
                .append(" | ").append(String.format("%-17s", event));
        if (fields.length > 0) {
            line.append(" |");
            for (int i = 0; i < fields.length; i += 2) {
                String key = String.valueOf(fields[i]);
                // a key with no value still shows up, so a mistake in the call is visible
                Object value = i + 1 < fields.length ? fields[i + 1] : "";
                line.append(' ').append(key).append('=').append(render(key, value));
            }
        }
        return line.toString().stripTrailing();
    }

    private static String render(String key, Object value) {
        if (key.toLowerCase().contains("password")) {
            return REDACTED;
        }
        String text = String.valueOf(value);
        boolean plain = !text.isEmpty() && text.chars().noneMatch(
                c -> Character.isWhitespace(c) || c == '"' || c == '=' || c == '|');
        if (plain) {
            return text;
        }
        return '"' + text.replace("\\", "\\\\")
                         .replace("\"", "\\\"")
                         .replace("\n", "\\n")
                         .replace("\r", "\\r") + '"';
    }
}
