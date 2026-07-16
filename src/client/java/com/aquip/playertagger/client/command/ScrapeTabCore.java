package com.aquip.playertagger.client.command;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Version-agnostic core of the {@code /playertagger:ScrapeTab} client command: turns the
 * current tab list into a CSV under {@code <game dir>/mods/playertagger/}, named after the
 * moment it ran. Column 1 is the IGN, column 2 is the UUID.
 *
 * <p>The per-version command glue (registration and reading the tab list, which both
 * changed across Minecraft versions) lives in each version family's {@code Compat} class;
 * it hands this core a plain list of {@code [name, uuid]} pairs.
 */
public final class ScrapeTabCore {

    // Colons are illegal in Windows filenames, so the timestamp uses dashes throughout.
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private ScrapeTabCore() {
    }

    /** Result of a scrape: whether it worked, a user-facing message, and the row count. */
    public static final class Outcome {
        public final boolean ok;
        public final String message;
        public final int count;

        Outcome(boolean ok, String message, int count) {
            this.ok = ok;
            this.message = message;
            this.count = count;
        }
    }

    /**
     * Writes the given {@code [name, uuid]} pairs to a timestamped CSV. Entries with a
     * null/empty name are skipped; a null uuid is written as an empty cell.
     */
    public static Outcome scrape(List<String[]> players) {
        StringBuilder csv = new StringBuilder("IGN,UUID\n");
        int count = 0;
        for (String[] player : players) {
            String name = player[0];
            if (name == null || name.isEmpty()) {
                continue;
            }
            String uuid = player.length > 1 && player[1] != null ? player[1] : "";
            csv.append(escape(name)).append(',').append(uuid).append('\n');
            count++;
        }

        Path dir = FabricLoader.getInstance().getGameDir().resolve("mods").resolve("playertagger");
        Path file = dir.resolve(LocalDateTime.now().format(FILE_STAMP) + ".csv");
        try {
            Files.createDirectories(dir);
            Files.write(file, csv.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return new Outcome(false, "Player Tagger: failed to write CSV - " + e.getMessage(), 0);
        }

        return new Outcome(true, "Player Tagger: wrote " + count + " players to " + file, count);
    }

    /** Minimal RFC-4180 CSV escaping for the rare IGN containing a comma, quote, or newline. */
    private static String escape(String value) {
        if (value.indexOf(',') >= 0 || value.indexOf('"') >= 0 || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0) {
            return '"' + value.replace("\"", "\"\"") + '"';
        }
        return value;
    }
}
