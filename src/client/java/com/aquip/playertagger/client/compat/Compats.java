package com.aquip.playertagger.client.compat;

/**
 * Loads the {@link CompatApi} implementation matching the running Minecraft version.
 * The implementation classes live at {@code com.aquip.playertagger.family.<id>.Compat}
 * and are only ever class-loaded here, after version detection — classes for other
 * versions stay untouched in the jar, so their (version-specific) Minecraft references
 * can never fail to resolve.
 */
public final class Compats {

    private static volatile CompatApi instance;

    private Compats() {
    }

    public static CompatApi get() {
        CompatApi result = instance;
        if (result == null) {
            synchronized (Compats.class) {
                result = instance;
                if (result == null) {
                    result = create();
                    instance = result;
                }
            }
        }
        return result;
    }

    private static CompatApi create() {
        String family = FamilySelector.current();
        if (family == null) {
            throw new IllegalStateException("Player Tagger does not support Minecraft "
                    + FamilySelector.minecraftVersion() + " (1.18.2 or newer is required)");
        }
        String className = "com.aquip.playertagger.family." + family + ".Compat";
        try {
            return (CompatApi) Class.forName(className).getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Player Tagger: failed to load version support '"
                    + family + "' for Minecraft " + FamilySelector.minecraftVersion(), e);
        }
    }
}
