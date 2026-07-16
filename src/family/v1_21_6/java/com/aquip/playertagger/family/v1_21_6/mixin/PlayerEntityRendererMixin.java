package com.aquip.playertagger.family.v1_21_6.mixin;

import com.aquip.playertagger.client.TagManager;
import com.aquip.playertagger.family.v1_21_6.PlayertaggerTagRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityAttachmentType;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the configured tag text on its own line just above a player's nametag.
 *
 * <p>Hooks {@link PlayerEntityRenderer#renderLabelIfPresent} at HEAD and draws each tag
 * line by delegating to {@code super.renderLabelIfPresent} (the plain EntityRenderer
 * label routine — an invokespecial, so vanilla's below-name score rendering and this
 * hook itself are not re-entered) with the MatrixStack pre-translated upward by one
 * nameplate line ({@code 9 * 1.15} label-pixels, scaled by {@code 0.025} into world
 * space). Long tags are drawn scaled-down; because the vanilla routine translates to
 * the label anchor itself, the pre-scale translation compensates by {@code (1 - scale)}
 * of the anchor position so the tag stays glued to the nameplate.
 *
 * <p>The player is looked up by {@code state.name} — the raw GameProfile name vanilla
 * stashes on the render state, immune to team prefixes/suffixes. An updateRenderState
 * hook fills in {@code nameLabelPos} for the local player — vanilla skips the camera
 * entity in {@code hasLabel}, leaving both {@code displayName} and {@code nameLabelPos}
 * null for "me" — so {@link LivingEntityRendererMixin} can draw the self tag when the
 * "show my tag" option is on (third person only, since the model isn't rendered in
 * first person).
 */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin
        extends LivingEntityRenderer<AbstractClientPlayerEntity, PlayerEntityRenderState, PlayerEntityModel>
        implements PlayertaggerTagRenderer {

    /** Tag pixel width at and below which the text renders at full size. */
    private static final int TAG_FULL_WIDTH = 60;
    /** Smallest scale a long tag may shrink to, so it stays legible. */
    private static final float TAG_MIN_SCALE = 0.5F;

    protected PlayerEntityRendererMixin(EntityRendererFactory.Context ctx,
                                        PlayerEntityModel model,
                                        float shadowRadius) {
        super(ctx, model, shadowRadius);
    }

    @Inject(method = "updateRenderState(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
            at = @At("TAIL"))
    private void playertagger$captureState(AbstractClientPlayerEntity player, PlayerEntityRenderState state,
                                           float tickDelta, CallbackInfo ci) {
        if (state.displayName != null) {
            return;
        }
        // Vanilla only writes nameLabelPos when the label is shown; when it is hidden the
        // reused state object keeps the previous entity's stale value. Clear it so a
        // nameLabelPos without a displayName unambiguously marks the self-tag case below.
        state.nameLabelPos = null;

        // Populate the local player's nameplate anchor so their own tag can be drawn above
        // their head. Mirrors vanilla's own anchor computation so the tag stacks at exactly
        // the spot a real nametag would. Only the self entity is touched, and only when the
        // feature is on; everything else keeps vanilla's behaviour.
        TagManager manager = TagManager.getInstance();
        if (!manager.isEnabled() || !manager.showSelf()) {
            return;
        }
        if (player != MinecraftClient.getInstance().player) {
            return;
        }
        state.nameLabelPos = player.getAttachments()
                .getPointNullable(EntityAttachmentType.NAME_TAG, 0, player.getLerpedYaw(tickDelta));
    }

    @Inject(method = "renderLabelIfPresent(Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;Lnet/minecraft/text/Text;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("HEAD"))
    private void playertagger$renderTag(PlayerEntityRenderState state, Text text, MatrixStack matrices,
                                        VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        playertagger$drawTag(state, matrices, vertexConsumers, light);
    }

    @Override
    public void playertagger$drawTag(PlayerEntityRenderState state, MatrixStack matrices,
                                     VertexConsumerProvider vertexConsumers, int light) {
        if (state.nameLabelPos == null) {
            return;
        }
        // A crouching player is deliberately keeping a low profile — vanilla dims their
        // nametag, and we go one further and hide the tag entirely.
        if (state.sneaking) {
            return;
        }
        String tag = TagManager.getInstance().tagFor(state.name);
        if (tag == null || tag.isEmpty()) {
            return;
        }

        String[] lines = TagManager.splitFormattedLines(tag);
        // Longer tags render progressively smaller. Derive one scale from the widest line
        // so every line shrinks together and the tag stays visually consistent.
        TextRenderer fontRenderer = MinecraftClient.getInstance().textRenderer;
        int maxWidth = 0;
        for (String line : lines) {
            maxWidth = Math.max(maxWidth, fontRenderer.getWidth(Text.literal(line)));
        }
        float scale = tagScale(maxWidth);

        // Vanilla shifts the name one nameplate line up when a below-name scoreboard
        // score is shown (state.playerName holds that score line); mirror that so the
        // tag stays above the name.
        int nameLines = state.playerName != null ? 2 : 1;

        // One nameplate line of vertical spacing, in world units (vanilla's stacked-label
        // spacing: 9 * 1.15 label-pixels scaled by 0.025 into world space).
        float lineStep = 9.0F * 1.15F * 0.025F;
        Vec3d pos = state.nameLabelPos;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isEmpty()) {
                continue;
            }
            int linesAboveName = lines.length - i;
            // Bottom line clears the full-size name by one full step; the gaps between the
            // tag's own lines scale with the font, so smaller text stacks more tightly.
            float lineOffset = lineStep * (nameLines + (linesAboveName - 1) * scale);
            matrices.push();
            // The vanilla routine translates by the label position (with pos.y raised by
            // 0.5) AFTER our transforms, so our scale would also scale that translation
            // and drag the tag off the player. Pre-compensate by (1 - scale) * pos so the
            // anchor stays on the nameplate, then add the upward line offset. With
            // scale == 1 this reduces to a plain upward translate.
            matrices.translate(
                    (float) ((1.0F - scale) * pos.x),
                    (float) ((1.0F - scale) * (pos.y + 0.5) + lineOffset),
                    (float) ((1.0F - scale) * pos.z)
            );
            matrices.scale(scale, scale, scale);
            super.renderLabelIfPresent(state, Text.literal(lines[i]), matrices, vertexConsumers, light);
            matrices.pop();
        }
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
}
