package com.aquip.playertagger.client.compat;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.util.Optional;

/**
 * Detects the running Minecraft version and maps it to a version family — the slice
 * of per-version code (mixins, Compat implementation, config screen) that matches the
 * game's APIs. Both the reflective {@link Compats} factory and the mixin gate
 * ({@link FamilyMixinPlugin}) key off this, so a single jar can carry every family and
 * activate exactly one.
 */
public final class FamilySelector {

    /** family id, first version it serves (inclusive), first version it no longer serves (exclusive). */
    private static final String[][] FAMILIES = {
            {"v1_18",   "1.18.2", "1.19"},
            {"v1_19",   "1.19",   "1.19.3"},
            {"v1_19_4", "1.19.3", "1.20"},
            {"v1_20",   "1.20",   "1.20.2"},
            {"v1_20_2", "1.20.2", "1.20.5"},
            {"v1_20_5", "1.20.5", "1.21.2"},
            {"v1_21_2", "1.21.2", "1.21.6"},
            {"v1_21_6", "1.21.6", "1.21.9"},
            {"v1_21_9", "1.21.9", null},
    };

    private static volatile String current;

    private FamilySelector() {
    }

    /** The family id for the running game, or {@code null} if the version is below 1.18.2. */
    public static String current() {
        String result = current;
        if (result == null) {
            result = select(minecraftVersion());
            current = result;
        }
        return result;
    }

    /** The running Minecraft version string, e.g. {@code "1.20.4"}. */
    public static String minecraftVersion() {
        Optional<ModContainer> minecraft = FabricLoader.getInstance().getModContainer("minecraft");
        return minecraft.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
    }

    static String select(String version) {
        int[] v = parse(version);
        for (String[] family : FAMILIES) {
            if (compare(v, parse(family[1])) >= 0
                    && (family[2] == null || compare(v, parse(family[2])) < 0)) {
                return family[0];
            }
        }
        return null;
    }

    /**
     * Extracts up to three leading numeric components from a version string
     * ({@code "1.20.4"} → {1, 20, 4}; missing parts are 0). Non-numeric trailers
     * (pre-releases like {@code "1.21.9-rc1"}) are ignored, which errs toward
     * treating a pre-release like its release.
     */
    static int[] parse(String version) {
        int[] parts = new int[3];
        int index = 0;
        int value = -1;
        for (int i = 0; i < version.length() && index < 3; i++) {
            char c = version.charAt(i);
            if (c >= '0' && c <= '9') {
                value = (value < 0 ? 0 : value * 10) + (c - '0');
            } else {
                if (value >= 0) {
                    parts[index++] = value;
                    value = -1;
                }
                if (c != '.') {
                    break;
                }
            }
        }
        if (value >= 0 && index < 3) {
            parts[index] = value;
        }
        return parts;
    }

    static int compare(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) {
                return Integer.compare(a[i], b[i]);
            }
        }
        return 0;
    }
}
