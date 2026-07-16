package com.aquip.playertagger.client.compat;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Gates each version family's mixin config on the running Minecraft version. Every
 * family's mixin json names this plugin; the family id is read from the config's
 * mixin package ({@code com.aquip.playertagger.family.<id>.mixin}) and the config's
 * mixins are applied only when it matches {@link FamilySelector#current()}. This is
 * what lets the merged jar list all families' configs side by side.
 */
public final class FamilyMixinPlugin implements IMixinConfigPlugin {

    private static final String FAMILY_PACKAGE_PREFIX = "com.aquip.playertagger.family.";

    private boolean active;

    @Override
    public void onLoad(String mixinPackage) {
        String family = null;
        if (mixinPackage.startsWith(FAMILY_PACKAGE_PREFIX)) {
            String rest = mixinPackage.substring(FAMILY_PACKAGE_PREFIX.length());
            int dot = rest.indexOf('.');
            family = dot < 0 ? rest : rest.substring(0, dot);
        }
        active = family != null && family.equals(FamilySelector.current());
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return active;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
