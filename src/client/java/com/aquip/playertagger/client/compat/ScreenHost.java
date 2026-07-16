package com.aquip.playertagger.client.compat;

/**
 * What the shared config-screen logic needs from the actual {@code Screen} object.
 * Each version family implements this on its own screen class (widget constructors,
 * rendering, and screen closing all changed across Minecraft versions); the shared
 * {@code TaggerConfigLogic} stays entirely Minecraft-free.
 */
public interface ScreenHost {

    int screenWidth();

    int screenHeight();

    /** The font's line height, for stacking preview lines. */
    int fontHeight();

    /** The local player's IGN, for the self-tag preview. */
    String selfUsername();

    TextFieldHandle addField(int x, int y, int width, int height, Msg label);

    ButtonHandle addButton(int x, int y, int width, int height, Msg label, Runnable onPress);

    /** Closes the screen (equivalent to pressing Done). */
    void closeScreen();
}
