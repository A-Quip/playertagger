package com.aquip.playertagger.client.gui;

import com.aquip.playertagger.client.compat.Msg;

/**
 * Minimal text-drawing surface handed to shared screen code. Each Minecraft version
 * family implements this over its own drawing API (DrawContext on 1.20+, MatrixStack +
 * DrawableHelper before that), so the screen logic itself can stay version-agnostic.
 * Text arrives as {@link Msg} — shared code must not reference Minecraft's Text type.
 */
public interface TaggerDrawer {
    /** Draws {@code text} centred on {@code centerX} with a shadow. Colour is ARGB. */
    void drawCenteredText(Msg text, int centerX, int y, int color);

    /** Draws {@code text} left-aligned at {@code x} with a shadow. Colour is ARGB. */
    void drawText(Msg text, int x, int y, int color);
}
