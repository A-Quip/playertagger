package com.aquip.playertagger.client.gui;

import com.aquip.playertagger.client.TagManager;
import com.aquip.playertagger.client.compat.ButtonHandle;
import com.aquip.playertagger.client.compat.Compats;
import com.aquip.playertagger.client.compat.Msg;
import com.aquip.playertagger.client.compat.ScreenHost;
import com.aquip.playertagger.client.compat.TagColor;
import com.aquip.playertagger.client.compat.TextFieldHandle;
import com.aquip.playertagger.client.config.TaggerConfig;

/**
 * The version-independent logic of the configuration GUI opened by the keybind: lets
 * the player point the mod at a Google Sheet, choose the range and the IGN/display
 * columns, and load the data.
 *
 * <p>Each version family provides the actual {@code Screen} subclass (widget creation,
 * rendering, and closing all changed across Minecraft versions) and forwards its
 * lifecycle here through {@link ScreenHost} and {@link TaggerDrawer}. This class must
 * not reference any Minecraft type — the single jar loads it on every game version.
 */
public final class TaggerConfigLogic {
    private static final int FIELD_WIDTH = 280;
    private static final int FIELD_HEIGHT = 20;

    private final ScreenHost host;

    private TextFieldHandle urlField;
    private TextFieldHandle rangeField;
    private TextFieldHandle ignField;
    private TextFieldHandle displayField;
    private TextFieldHandle apiKeyField;
    private ButtonHandle toggleButton;
    private ButtonHandle selfButton;
    private ButtonHandle headerButton;
    private ButtonHandle headerTagsButton;

    private Msg status = Msg.of("");

    public TaggerConfigLogic(ScreenHost host) {
        this.host = host;
    }

    /** Builds the widgets; call from the screen's {@code init}. */
    public void init() {
        TaggerConfig config = TagManager.getInstance().config();
        int centerX = host.screenWidth() / 2;
        int left = centerX - FIELD_WIDTH / 2;
        int y = 50;

        urlField = host.addField(left, y, FIELD_WIDTH, FIELD_HEIGHT, Msg.of("Google Sheets link"));
        urlField.setMaxLength(2048);
        urlField.setText(config.sheetUrl);
        y += 45;

        rangeField = host.addField(left, y, FIELD_WIDTH, FIELD_HEIGHT, Msg.of("Range"));
        rangeField.setMaxLength(256);
        rangeField.setText(config.range);
        y += 45;

        // IGN column and display column sit side by side.
        int half = (FIELD_WIDTH - 10) / 2;
        ignField = host.addField(left, y, half, FIELD_HEIGHT, Msg.of("IGN column"));
        ignField.setMaxLength(3);
        ignField.setText(config.ignColumn);

        displayField = host.addField(left + half + 10, y, half, FIELD_HEIGHT, Msg.of("Display column"));
        displayField.setMaxLength(3);
        displayField.setText(config.displayColumn);
        y += 50;

        apiKeyField = host.addField(left, y, FIELD_WIDTH, FIELD_HEIGHT, Msg.of("Google Sheets API key"));
        apiKeyField.setMaxLength(256);
        apiKeyField.setText(config.apiKey);
        y += 45;

        toggleButton = host.addButton(left, y, half, 20, toggleLabel(), this::onToggle);
        headerButton = host.addButton(left + half + 10, y, half, 20, headerLabel(), this::onToggleHeader);
        y += 25;

        // Show the local player's own tag above their own head (third person only).
        selfButton = host.addButton(left, y, FIELD_WIDTH, 20, selfLabel(), this::onToggleSelf);
        y += 25;

        // Sub-option of Header: only shown while Header is on.
        headerTagsButton = host.addButton(left, y, FIELD_WIDTH, 20, headerTagsLabel(), this::onToggleHeaderTags);
        headerTagsButton.setVisible(TagManager.getInstance().showHeader());
        y += 25;

        host.addButton(left, y, half, 20, Msg.of("Load data"), this::onLoad);
        host.addButton(left + half + 10, y, half, 20, Msg.of("Done"), host::closeScreen);

        if (TagManager.getInstance().tagCount() > 0) {
            status = Msg.of(TagManager.getInstance().tagCount() + " players loaded.", TagColor.GRAY);
        }
    }

    private void applyToConfig() {
        TaggerConfig config = TagManager.getInstance().config();
        config.sheetUrl = urlField.getText().trim();
        config.range = rangeField.getText().trim();
        config.ignColumn = ignField.getText().trim();
        config.displayColumn = displayField.getText().trim();
        config.apiKey = apiKeyField.getText().trim();
        TagManager.getInstance().saveConfig();
    }

    private static Msg onOff(String prefix, boolean on) {
        return Msg.of(prefix).then(on ? "ON" : "OFF", on ? TagColor.GREEN : TagColor.RED);
    }

    private Msg toggleLabel() {
        return onOff("Tags: ", TagManager.getInstance().isEnabled());
    }

    private void onToggle() {
        TagManager.getInstance().toggleEnabled();
        toggleButton.setLabel(toggleLabel());
    }

    private Msg selfLabel() {
        return onOff("Show My Tag: ", TagManager.getInstance().showSelf());
    }

    private void onToggleSelf() {
        TagManager.getInstance().toggleShowSelf();
        selfButton.setLabel(selfLabel());
    }

    private Msg headerLabel() {
        return onOff("Header: ", TagManager.getInstance().showHeader());
    }

    private void onToggleHeader() {
        boolean on = TagManager.getInstance().toggleShowHeader();
        headerButton.setLabel(headerLabel());
        headerTagsButton.setVisible(on);
    }

    private Msg headerTagsLabel() {
        return onOff("Header Tags: ", TagManager.getInstance().headerTags());
    }

    private void onToggleHeaderTags() {
        TagManager.getInstance().toggleHeaderTags();
        headerTagsButton.setLabel(headerTagsLabel());
    }

    private void onLoad() {
        applyToConfig();
        status = Msg.of("Loading...", TagColor.YELLOW);
        TagManager.getInstance().reload(result -> Compats.get().runOnClient(() -> {
            if (!result.ok()) {
                status = Msg.of(result.error(), TagColor.RED);
            } else if (result.warning() != null) {
                status = Msg.of("Loaded " + result.rows().size() + " players. " + result.warning(),
                        TagColor.YELLOW);
            } else {
                status = Msg.of("Loaded " + result.rows().size() + " players.", TagColor.GREEN);
            }
        }));
    }

    /** Draws the labels, preview, and status line; call after the widgets have rendered. */
    public void renderContent(TaggerDrawer drawer) {
        int centerX = host.screenWidth() / 2;
        int left = centerX - FIELD_WIDTH / 2;

        renderSelfTagPreview(drawer, centerX);
        drawer.drawCenteredText(Msg.of("Player Tagger"), centerX, 20, 0xFFFFFFFF);

        drawer.drawText(Msg.of("Google Sheets link (paste the share URL)"),
                left, 38, 0xFFA0A0A0);
        drawer.drawText(Msg.of("Range (e.g. A1:C500, blank = whole sheet)"),
                left, 83, 0xFFA0A0A0);
        drawer.drawText(Msg.of("IGN column (e.g. A)"),
                left, 128, 0xFFA0A0A0);
        drawer.drawText(Msg.of("Display column (e.g. B)"),
                left + (FIELD_WIDTH - 10) / 2 + 10, 128, 0xFFA0A0A0);
        drawer.drawText(Msg.of("Google Sheets API key (optional, enables cell text colours)"),
                left, 178, 0xFFA0A0A0);

        drawer.drawCenteredText(status, centerX, host.screenHeight() - 40, 0xFFFFFFFF);
    }

    /**
     * Draws, at the very top of the screen, the tag that the local player's own IGN
     * would currently render above their nametag — a live preview that reflects the
     * loaded data and the Header/Header Tags toggles. Shows a faint hint when no tag
     * applies (untagged IGN, no data loaded, or tags disabled).
     */
    private void renderSelfTagPreview(TaggerDrawer drawer, int centerX) {
        String ign = host.selfUsername();
        String tag = TagManager.getInstance().tagFor(ign);
        if (tag == null) {
            drawer.drawCenteredText(Msg.of("No tag for " + ign, TagColor.DARK_GRAY), centerX, 6, 0xFFFFFFFF);
            return;
        }
        // Mirror the in-world renderer: each newline becomes its own stacked line,
        // carrying colour/style across the breaks. The legacy § codes inside the line
        // survive Msg untouched and are interpreted by the game's text renderer.
        int y = 6;
        for (String line : TagManager.splitFormattedLines(tag)) {
            drawer.drawCenteredText(Msg.of(line), centerX, y, 0xFFFFFFFF);
            y += host.fontHeight() + 1;
        }
    }

    /** Persists the fields; call when the screen closes (Esc or Done). */
    public void onClose() {
        applyToConfig();
    }
}
