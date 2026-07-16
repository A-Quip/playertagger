package com.aquip.playertagger.client.compat;

/**
 * The full surface through which shared code touches Minecraft. One implementation
 * per version family (at {@code com.aquip.playertagger.family.<id>.Compat}); the
 * matching one is instantiated reflectively by {@link Compats} after detecting the
 * running game version. Shared classes must reference no Minecraft types at all —
 * that is what lets a single jar serve 1.18.2 through the latest release.
 */
public interface CompatApi {

    /** Registers a keybinding under the mod's category in the vanilla controls screen. */
    KeyHandle registerKeyBinding(String translationKey, int glfwKeyCode);

    /** Runs {@code handler} at the end of every client tick. */
    void registerEndTick(Runnable handler);

    /** Whether a world is loaded and the local player exists. */
    boolean isInGame();

    /** Schedules {@code task} on the client main thread. */
    void runOnClient(Runnable task);

    /** Shows {@code message} in the action bar (above the hotbar). */
    void sendActionBar(Msg message);

    /** Opens the mod's config screen over whatever screen is currently open. */
    void openConfigScreen();

    /** Registers the {@code /playertagger:ScrapeTab} client command. */
    void registerScrapeTabCommand();
}
