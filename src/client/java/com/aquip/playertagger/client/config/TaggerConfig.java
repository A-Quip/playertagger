package com.aquip.playertagger.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persisted user settings for the player tagger. Stored as JSON in the Fabric
 * config directory so the configured sheet survives between sessions.
 */
public class TaggerConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("playertagger.json");

    /** Link to the Google Sheet, e.g. https://docs.google.com/spreadsheets/d/<id>/edit#gid=0 */
    public String sheetUrl = "";
    /** A1-style range limiting which cells are read, e.g. "A1:C500" or "Sheet1!A1:C500". May be blank for the whole sheet. */
    public String range = "";
    /** Spreadsheet column letter holding the player IGN, e.g. "A". */
    public String ignColumn = "A";
    /** Spreadsheet column letter holding the text to show above the nametag, e.g. "B". */
    public String displayColumn = "B";
    /** Optional Google Sheets API key. When set, each cell's font colour is read and applied to its tag. */
    public String apiKey = "";
    /** Whether tags are rendered above nametags at all. */
    public boolean enabled = true;
    /**
     * Whether your own tag is drawn above your own head. Vanilla never renders the local
     * player's nameplate, so this is opt-in and only visible in third person (F5).
     */
    public boolean showSelf = false;
    /** Whether cycling the display column announces "Now showing <header>" using the column's header text. */
    public boolean showHeader = false;
    /** Whether player tags are prefixed with the column header, i.e. "<header>: <value>" instead of "<value>". */
    public boolean headerTags = false;

    public static TaggerConfig load() {
        try {
            if (Files.exists(PATH)) {
                // Files.readString is Java 11+; stay on Java 8 APIs for the 1.16 build.
                String json = new String(Files.readAllBytes(PATH), StandardCharsets.UTF_8);
                TaggerConfig loaded = GSON.fromJson(json, TaggerConfig.class);
                if (loaded != null) {
                    return loaded;
                }
            }
        } catch (IOException | RuntimeException e) {
            // Corrupt or unreadable config: fall back to defaults rather than crashing the client.
        }
        return new TaggerConfig();
    }

    public void save() {
        try {
            Files.createDirectories(PATH.getParent());
            Files.write(PATH, GSON.toJson(this).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // Non-fatal: settings simply won't persist this session.
        }
    }
}
