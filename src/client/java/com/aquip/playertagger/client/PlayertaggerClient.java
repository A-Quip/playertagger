package com.aquip.playertagger.client;

import com.aquip.playertagger.client.compat.CompatApi;
import com.aquip.playertagger.client.compat.Compats;
import com.aquip.playertagger.client.compat.KeyHandle;
import com.aquip.playertagger.client.compat.Msg;
import com.aquip.playertagger.client.compat.TagColor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;

/**
 * Client entrypoint. Everything that touches Minecraft goes through the per-version
 * {@code Compat} implementation resolved at runtime by {@link Compats} — this class
 * (like all shared code) references no Minecraft types at all, which is what lets a
 * single jar serve every supported game version.
 */
public class PlayertaggerClient implements ClientModInitializer {

    // log4j rather than slf4j: log4j-api exists across every supported version.
    private static final Logger LOGGER = LogManager.getLogger("playertagger");

    private static KeyHandle openConfigKey;
    private static KeyHandle cycleColumnKey;
    private static KeyHandle quickLoadKey;

    @Override
    public void onInitializeClient() {
        // Log the build version on startup so it's obvious when a freshly built copy
        // is running (the version auto-increments each build; see build.gradle).
        FabricLoader.getInstance().getModContainer("playertagger").ifPresent(container ->
                LOGGER.info("Player Tagger {} loaded", container.getMetadata().getVersion().getFriendlyString()));

        final CompatApi compat = Compats.get();

        // Registered into the vanilla controls screen under the mod's own category.
        openConfigKey = compat.registerKeyBinding("key.playertagger.open_config", GLFW.GLFW_KEY_LEFT_BRACKET);
        cycleColumnKey = compat.registerKeyBinding("key.playertagger.cycle_column", GLFW.GLFW_KEY_RIGHT_BRACKET);
        quickLoadKey = compat.registerKeyBinding("key.playertagger.quick_load", GLFW.GLFW_KEY_BACKSLASH);

        // Client command: /playertagger:ScrapeTab -> dumps the tab list to a CSV.
        compat.registerScrapeTabCommand();

        // Eagerly load any previously configured sheet on first tick.
        TagManager.getInstance();

        compat.registerEndTick(() -> {
            while (openConfigKey.wasPressed()) {
                if (compat.isInGame()) {
                    compat.openConfigScreen();
                }
            }
            while (cycleColumnKey.wasPressed()) {
                if (!compat.isInGame()) {
                    continue;
                }
                TagManager manager = TagManager.getInstance();
                String column = manager.cycleDisplayColumn();
                Msg feedback;
                if (column == null) {
                    feedback = Msg.of("Player Tagger: no other column to show", TagColor.GRAY);
                } else if (manager.showHeader()) {
                    // With the Header setting on, announce the column by its header text.
                    String header = manager.currentHeader();
                    feedback = Msg.of("Now showing " + (header != null ? header : column), TagColor.AQUA);
                } else {
                    feedback = Msg.of("Player Tagger: showing column " + column, TagColor.AQUA);
                }
                compat.sendActionBar(feedback);
            }
            while (quickLoadKey.wasPressed()) {
                if (!compat.isInGame()) {
                    continue;
                }
                TagManager manager = TagManager.getInstance();
                if (manager.isLoading()) {
                    compat.sendActionBar(Msg.of("Player Tagger: already refreshing...", TagColor.GRAY));
                    continue;
                }
                compat.sendActionBar(Msg.of("Player Tagger: refreshing...", TagColor.YELLOW));
                // reload runs on a background thread; bounce the result back onto the
                // client thread before touching the player to send action-bar feedback.
                manager.reload(result -> compat.runOnClient(() -> {
                    if (!compat.isInGame()) {
                        return;
                    }
                    Msg msg = result.ok()
                            ? Msg.of("Player Tagger: loaded " + result.rows().size() + " players", TagColor.GREEN)
                            : Msg.of("Player Tagger: " + result.error(), TagColor.RED);
                    compat.sendActionBar(msg);
                }));
            }
        });
    }
}
