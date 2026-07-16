package com.aquip.playertagger.client.compat;

/**
 * Version-independent stand-in for Minecraft's {@code Formatting} colours. Shared code
 * must not reference Minecraft classes (a single jar serves every game version, and a
 * class mentioning a renamed/removed Minecraft symbol fails to load), so messages are
 * built from these and each version family maps them to the real formatting enum.
 */
public enum TagColor {
    NONE,
    GREEN,
    RED,
    GRAY,
    DARK_GRAY,
    AQUA,
    YELLOW
}
