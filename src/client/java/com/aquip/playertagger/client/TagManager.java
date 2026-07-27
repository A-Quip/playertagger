package com.aquip.playertagger.client;

import com.aquip.playertagger.client.config.TaggerConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Central state for the mod: the active configuration and the most recently
 * loaded tag table. Reads (from the render thread) and writes (from a background
 * fetch thread) are coordinated through volatile/atomic references so no locking
 * is needed on the hot render path.
 *
 * <p>The full range is kept in memory, so switching which column is "on display"
 * (via {@link #cycleDisplayColumn()}) is instant and needs no network round-trip.
 */
public final class TagManager {
    private static final TagManager INSTANCE = new TagManager();

    /** Immutable snapshot of a loaded table, swapped atomically on reload/cycle. */
    private static final class Table {
        static final Table EMPTY = new Table(Collections.<String, List<String>>emptyMap(),
                Collections.<String>emptyList(), -1, -1, 0, 0);

        final Map<String, List<String>> rows;
        final List<String> header;
        final int ignRelIndex;
        final int displayRelIndex;
        final int columnCount;
        final int rangeStart;

        Table(Map<String, List<String>> rows, List<String> header, int ignRelIndex,
              int displayRelIndex, int columnCount, int rangeStart) {
            this.rows = rows;
            this.header = header;
            this.ignRelIndex = ignRelIndex;
            this.displayRelIndex = displayRelIndex;
            this.columnCount = columnCount;
            this.rangeStart = rangeStart;
        }
    }

    private volatile TaggerConfig config = TaggerConfig.load();
    private final AtomicReference<Table> table = new AtomicReference<Table>(Table.EMPTY);
    private volatile boolean loading = false;

    private TagManager() {
    }

    public static TagManager getInstance() {
        return INSTANCE;
    }

    public TaggerConfig config() {
        return config;
    }

    public boolean isLoading() {
        return loading;
    }

    public boolean isEnabled() {
        return config.enabled;
    }

    public boolean showSelf() {
        return config.showSelf;
    }

    /** Flips the "show my own tag above my head" switch, persists it, and returns the new state. */
    public boolean toggleShowSelf() {
        config.showSelf = !config.showSelf;
        saveConfig();
        return config.showSelf;
    }

    public int tagCount() {
        return table.get().rows.size();
    }

    /** Returns the display text for a player name, or {@code null} if untagged or disabled. */
    public String tagFor(String playerName) {
        if (!config.enabled || playerName == null) {
            return null;
        }
        Table t = table.get();
        List<String> row = t.rows.get(playerName.toLowerCase(Locale.ROOT));
        if (row == null || t.displayRelIndex < 0 || t.displayRelIndex >= row.size()) {
            return null;
        }
        String value = row.get(t.displayRelIndex);
        if (value.isEmpty()) {
            return null;
        }
        // With header tags on, prefix the value with the displayed column's header.
        if (config.showHeader && config.headerTags) {
            int idx = t.displayRelIndex;
            if (idx >= 0 && idx < t.header.size()) {
                String header = t.header.get(idx);
                if (header != null && !header.isEmpty()) {
                    // Header in light blue (aqua), value in red; reset between so the
                    // separator and value don't inherit the header's colour.
                    return "§b" + withDefaultColor(header, "§b") + "§r: §c" + withDefaultColor(value, "§c");
                }
            }
        }
        // No header shown: still give the value its red default. Any colour embedded in the
        // cell (from the sheet's font colour) follows and overrides it, so coloured cells
        // keep their own colour while uncoloured ones aren't left plain white.
        return "§c" + withDefaultColor(value, "§c");
    }

    /**
     * Replaces reset codes ({@code §r}) embedded in sheet text with the tag's default
     * colour for that context. A reset marks "back to the sheet's default colour" —
     * spliced in by the fetcher for the default-coloured runs of a multi-coloured cell,
     * or typed as {@code &r} in the sheet — and on a tag that default is the surrounding
     * default colour, not vanilla's white. A colour code clears active styles exactly
     * like {@code §r} does, so the substitution changes nothing else.
     */
    private static String withDefaultColor(String text, String defaultCode) {
        if (text.indexOf('§') < 0) {
            return text;
        }
        return text.replace("§r", defaultCode).replace("§R", defaultCode);
    }

    /**
     * Returns the header text for the currently displayed column — the top row of the
     * range at that column — or {@code null} if no header is available.
     */
    public String currentHeader() {
        Table t = table.get();
        int idx = t.displayRelIndex;
        if (idx < 0 || idx >= t.header.size()) {
            return null;
        }
        String value = t.header.get(idx);
        return value == null || value.isEmpty() ? null : value;
    }

    public boolean showHeader() {
        return config.showHeader;
    }

    /** Flips the header-announcement switch, persists it, and returns the new state. */
    public boolean toggleShowHeader() {
        config.showHeader = !config.showHeader;
        saveConfig();
        return config.showHeader;
    }

    /**
     * Splits {@code text} on newlines, propagating the active legacy ({@code §}) colour and
     * style across each break. Minecraft renders each line independently and would otherwise
     * reset formatting, so a multi-line value loses the colour set on its first line. Here the
     * colour/styles in effect at the end of a line are re-applied at the start of the next, so
     * the whole tag stays coloured. A colour code or {@code §r} clears active styles, matching
     * vanilla's legacy formatting rules.
     */
    public static String[] splitFormattedLines(String text) {
        List<String> lines = new ArrayList<String>();
        StringBuilder line = new StringBuilder();
        char color = 0;
        StringBuilder styles = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                lines.add(line.toString());
                line = new StringBuilder();
                if (color != 0) {
                    line.append('§').append(color);
                }
                for (int s = 0; s < styles.length(); s++) {
                    line.append('§').append(styles.charAt(s));
                }
                continue;
            }
            line.append(c);
            if (c == '§' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(i + 1));
                line.append(text.charAt(i + 1));
                i++;
                if ("0123456789abcdef".indexOf(code) >= 0) {
                    color = code;
                    styles.setLength(0);
                } else if (code == 'r') {
                    color = 0;
                    styles.setLength(0);
                } else if ("klmno".indexOf(code) >= 0 && styles.indexOf(String.valueOf(code)) < 0) {
                    styles.append(code);
                }
            }
        }
        lines.add(line.toString());
        return lines.toArray(new String[0]);
    }

    public boolean headerTags() {
        return config.headerTags;
    }

    /** Flips the "<header>: <value>" tag-prefix switch, persists it, and returns the new state. */
    public boolean toggleHeaderTags() {
        config.headerTags = !config.headerTags;
        saveConfig();
        return config.headerTags;
    }

    /** Persists the current configuration to disk. */
    public void saveConfig() {
        config.save();
    }

    /** Flips the master enable switch, persists it, and returns the new state. */
    public boolean toggleEnabled() {
        config.enabled = !config.enabled;
        saveConfig();
        return config.enabled;
    }

    /**
     * Advances the active display column to the next populated column in the range
     * (skipping the IGN column, wrapping around), persists it, and returns the new
     * column letter — or {@code null} if there is nothing to cycle.
     */
    public String cycleDisplayColumn() {
        Table t = table.get();
        if (t.columnCount <= 1) {
            return null;
        }
        int next = t.displayRelIndex;
        for (int step = 0; step < t.columnCount; step++) {
            next = Math.floorMod(next + 1, t.columnCount);
            if (next != t.ignRelIndex) {
                break;
            }
        }
        if (next == t.displayRelIndex) {
            return null;
        }
        table.set(new Table(t.rows, t.header, t.ignRelIndex, next, t.columnCount, t.rangeStart));
        String letter = SheetFetcher.indexToColumn(t.rangeStart + next);
        config.displayColumn = letter;
        saveConfig();
        return letter;
    }

    /**
     * Fetches the sheet described by the current config on a background thread.
     * {@code onDone} is invoked (on that background thread) with the result so the
     * GUI can report success or an error.
     */
    public void reload(final Consumer<SheetFetcher.Result> onDone) {
        if (loading) {
            return;
        }
        loading = true;
        final TaggerConfig snapshot = config;
        CompletableFuture
                .supplyAsync(() -> SheetFetcher.fetch(snapshot))
                .whenComplete((result, throwable) -> {
                    try {
                        if (throwable == null && result != null && result.ok()) {
                            table.set(buildTable(snapshot, result));
                        }
                        if (onDone != null) {
                            if (throwable != null) {
                                onDone.accept(SheetFetcher.Result.error(throwable.getMessage()));
                            } else {
                                onDone.accept(result);
                            }
                        }
                    } finally {
                        loading = false;
                    }
                });
    }

    private static Table buildTable(TaggerConfig config, SheetFetcher.Result result) {
        int rangeStart = SheetFetcher.rangeStartColumnIndex(config.range);
        int ignRel = SheetFetcher.columnToIndex(config.ignColumn) - rangeStart;
        int displayRel = SheetFetcher.columnToIndex(config.displayColumn) - rangeStart;
        if (displayRel < 0 || displayRel >= result.columnCount()) {
            displayRel = ignRel == 0 && result.columnCount() > 1 ? 1 : 0;
        }
        return new Table(
                Collections.unmodifiableMap(new HashMap<String, List<String>>(result.rows())),
                Collections.unmodifiableList(new ArrayList<String>(result.header())),
                ignRel, displayRel, result.columnCount(), rangeStart);
    }
}
