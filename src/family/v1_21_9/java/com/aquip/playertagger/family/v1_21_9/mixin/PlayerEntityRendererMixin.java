package com.aquip.playertagger.family.v1_21_9.mixin;

import com.aquip.playertagger.client.TagManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityAttachmentType;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the configured tag text on its own line just above a player's nametag.
 *
 * <p>Hooks {@link PlayerEntityRenderer#renderLabelIfPresent} and submits an extra
 * label at the same billboarded position as the vanilla name, raised by exactly one
 * nameplate line. The vertical step reuses vanilla's own line spacing
 * ({@code 9 * 1.15} label-pixels, scaled by {@code 0.025} into world space) applied
 * as a matrix translate, so the tag stacks above the name with identical spacing to
 * vanilla's stacked lines. The {@code base} pixel offset still mirrors vanilla's
 * {@code extraEars} lift ({@code -10}) so tags clear deadmau5 ears too.
 */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {

    /** Tag pixel width at and below which the text renders at full size. */
    private static final int TAG_FULL_WIDTH = 60;
    /** Smallest scale a long tag may shrink to, so it stays legible. */
    private static final float TAG_MIN_SCALE = 0.5F;

    @Inject(method = "renderLabelIfPresent", at = @At("HEAD"))
    private void playertagger$renderTag(PlayerEntityRenderState state,
                                        MatrixStack matrices,
                                        OrderedRenderCommandQueue queue,
                                        CameraRenderState cameraState,
                                        CallbackInfo ci) {
        // Gate on the label anchor rather than displayName. For other players vanilla only
        // sets nameLabelPos when their nametag is actually shown (so a hidden nametag means
        // no tag here), and it always pairs nameLabelPos with displayName. For the local
        // player vanilla never sets either — playertagger$selfNameLabelPos fills in
        // nameLabelPos when "show my tag" is on, so anchoring on it covers both cases.
        if (state.nameLabelPos == null) {
            return;
        }

        // A crouching player is deliberately keeping a low profile — vanilla dims their
        // nametag, and we go one further and hide the tag entirely.
        if (state.sneaking) {
            return;
        }

        String ign = resolveName(state);
        if (ign == null) {
            return;
        }
        String tag = TagManager.getInstance().tagFor(ign);
        if (tag == null || tag.isEmpty()) {
            return;
        }

        // Mirror vanilla's own ear-lift for the pixel offset.
        int base = state.extraEars ? -10 : 0;

        String[] lines = TagManager.splitFormattedLines(tag);
        // Longer tags render progressively smaller. Derive one scale from the widest line
        // so every line shrinks together and the tag stays visually consistent.
        TextRenderer fontRenderer = MinecraftClient.getInstance().textRenderer;
        int maxWidth = 0;
        for (String line : lines) {
            maxWidth = Math.max(maxWidth, fontRenderer.getWidth(Text.literal(line)));
        }
        float scale = tagScale(maxWidth);

        // One nameplate line of vertical spacing, in world units. This matches vanilla's own
        // stacked-label spacing (PlayerEntityRenderer#renderLabelIfPresent shifts its second
        // line by 9 * 1.15 in label space, scaled by 0.025 into world space). +Y is up there,
        // so each tag line is lifted ABOVE the name: the last line sits one step up and
        // earlier lines stack higher, giving natural top-to-bottom reading order.
        float lineStep = 9.0F * 1.15F * 0.025F;
        Vec3d pos = state.nameLabelPos;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isEmpty()) {
                continue;
            }
            int linesAboveName = lines.length - i;
            // Bottom line clears the full-size name by one full step; the gaps between the
            // tag's own lines scale with the font, so smaller text stacks more tightly.
            float lineOffset = lineStep * (1.0F + (linesAboveName - 1) * scale);
            matrices.push();
            // submitLabel translates by the label position (with pos.y raised by 0.5) AFTER
            // our transforms, so our scale would also scale that translation and drag the tag
            // off the player. Pre-compensate by (1 - scale) * pos so the anchor stays on the
            // nameplate, then add the upward line offset. With scale == 1 this reduces to a
            // plain upward translate.
            matrices.translate(
                    (1.0F - scale) * pos.x,
                    (1.0F - scale) * (pos.y + 0.5) + lineOffset,
                    (1.0F - scale) * pos.z
            );
            matrices.scale(scale, scale, scale);
            queue.submitLabel(
                    matrices,
                    pos,
                    base,
                    Text.literal(lines[i]),
                    !state.sneaking,
                    state.light,
                    state.squaredDistanceToCamera,
                    cameraState
            );
            matrices.pop();
        }
    }

    /**
     * Populates the local player's nameplate anchor so their own tag can be drawn above their
     * head. Vanilla skips the camera entity in {@code hasLabel}, leaving {@code displayName} and
     * {@code nameLabelPos} null for the self player, so without this the render hook above always
     * bails for "me". Here we mirror vanilla's own anchor computation
     * ({@link net.minecraft.client.render.entity.EntityRenderer#updateRenderState}) so the tag
     * stacks at exactly the same spot a real nametag would. Only the self entity is touched, and
     * only when the feature is on; everything else keeps vanilla's behaviour.
     *
     * <p>This naturally only shows in third person, since the player model isn't rendered at all
     * in first person.
     */
    @Inject(method = "updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
            at = @At("TAIL"))
    private void playertagger$selfNameLabelPos(PlayerLikeEntity entity,
                                               PlayerEntityRenderState state,
                                               float tickProgress,
                                               CallbackInfo ci) {
        TagManager manager = TagManager.getInstance();
        if (!manager.isEnabled() || !manager.showSelf()) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity self = client.player;
        // state.id is assigned in updateRenderState before this TAIL hook, so it's safe to read.
        if (self == null || state.id != self.getId() || state.nameLabelPos != null) {
            return;
        }
        state.nameLabelPos = self.getAttachments()
                .getPointNullable(EntityAttachmentType.NAME_TAG, 0, self.getLerpedYaw(tickProgress));
    }

    /**
     * Scale factor for a tag of the given rendered pixel width: full size up to
     * {@link #TAG_FULL_WIDTH}, then shrinking in inverse proportion to width so longer
     * tags get progressively smaller, floored at {@link #TAG_MIN_SCALE}.
     */
    private static float tagScale(int width) {
        if (width <= TAG_FULL_WIDTH) {
            return 1.0F;
        }
        return Math.max(TAG_MIN_SCALE, (float) TAG_FULL_WIDTH / width);
    }

    /**
     * Resolves the player's real IGN. Prefers the {@link com.mojang.authlib.GameProfile}
     * name (immune to team prefixes/suffixes); falls back to the rendered name text.
     */
    private static String resolveName(PlayerEntityRenderState state) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world != null) {
            Entity entity = client.world.getEntityById(state.id);
            if (entity instanceof PlayerEntity player) {
                return player.getGameProfile().name();
            }
        }
        return state.displayName != null ? state.displayName.getString() : null;
    }
}
