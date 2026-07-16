package com.aquip.playertagger.family.v1_20_5.mixin;

import com.aquip.playertagger.client.TagManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityAttachmentType;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardObjective;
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
 * the label anchor itself (the NAME_TAG attachment point, y raised by 0.5), the
 * pre-scale translation compensates by {@code (1 - scale)} of that anchor so the tag
 * stays glued to the nameplate.
 *
 * <p>The local player's own model never gets a vanilla label ({@code hasLabel} skips
 * the camera entity), so a TAIL hook on {@link PlayerEntityRenderer#render} draws the
 * tag for "me" when the "show my tag" option is on — naturally third-person only,
 * since the player model isn't rendered at all in first person.
 */
@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin
        extends LivingEntityRenderer<AbstractClientPlayerEntity, PlayerEntityModel<AbstractClientPlayerEntity>> {

    /** Tag pixel width at and below which the text renders at full size. */
    private static final int TAG_FULL_WIDTH = 60;
    /** Smallest scale a long tag may shrink to, so it stays legible. */
    private static final float TAG_MIN_SCALE = 0.5F;

    protected PlayerEntityRendererMixin(EntityRendererFactory.Context ctx,
                                        PlayerEntityModel<AbstractClientPlayerEntity> model,
                                        float shadowRadius) {
        super(ctx, model, shadowRadius);
    }

    @Inject(method = "renderLabelIfPresent(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/text/Text;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IF)V",
            at = @At("HEAD"))
    private void playertagger$renderTag(AbstractClientPlayerEntity player, Text text, MatrixStack matrices,
                                        VertexConsumerProvider vertexConsumers, int light, float tickDelta,
                                        CallbackInfo ci) {
        playertagger$drawTag(player, matrices, vertexConsumers, light, tickDelta);
    }

    @Inject(method = "render(Lnet/minecraft/client/network/AbstractClientPlayerEntity;FFLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("TAIL"))
    private void playertagger$renderSelfTag(AbstractClientPlayerEntity player, float yaw, float tickDelta,
                                            MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                                            CallbackInfo ci) {
        TagManager manager = TagManager.getInstance();
        if (!manager.isEnabled() || !manager.showSelf()) {
            return;
        }
        if (player != MinecraftClient.getInstance().player) {
            return;
        }
        // If vanilla rendered a label (e.g. while spectating another entity), the HEAD
        // hook above already drew the tag.
        if (this.hasLabel(player)) {
            return;
        }
        playertagger$drawTag(player, matrices, vertexConsumers, light, tickDelta);
    }

    private void playertagger$drawTag(AbstractClientPlayerEntity player, MatrixStack matrices,
                                      VertexConsumerProvider vertexConsumers, int light, float tickDelta) {
        // A crouching player is deliberately keeping a low profile — vanilla dims their
        // nametag, and we go one further and hide the tag entirely.
        if (player.isSneaky()) {
            return;
        }
        String tag = TagManager.getInstance().tagFor(player.getGameProfile().getName());
        if (tag == null || tag.isEmpty()) {
            return;
        }
        // The anchor the vanilla label routine translates to: the NAME_TAG attachment
        // point (its y raised by 0.5 inside the routine). No point means no nameplate.
        Vec3d anchor = player.getAttachments()
                .getPointNullable(EntityAttachmentType.NAME_TAG, 0, player.getYaw(tickDelta));
        if (anchor == null) {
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
        // score is shown; mirror that so the tag stays above the name.
        int nameLines = playertagger$scoreShown(player) ? 2 : 1;

        // One nameplate line of vertical spacing, in world units (vanilla's stacked-label
        // spacing: 9 * 1.15 label-pixels scaled by 0.025 into world space).
        float lineStep = 9.0F * 1.15F * 0.025F;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isEmpty()) {
                continue;
            }
            int linesAboveName = lines.length - i;
            // Bottom line clears the full-size name by one full step; the gaps between the
            // tag's own lines scale with the font, so smaller text stacks more tightly.
            float lineOffset = lineStep * (nameLines + (linesAboveName - 1) * scale);
            matrices.push();
            // The vanilla routine translates by the anchor AFTER our transforms, so our
            // scale would also scale that translation and drag the tag off the player.
            // Pre-compensate by (1 - scale) * anchor so the label origin stays on the
            // nameplate, then add the upward line offset. With scale == 1 this reduces
            // to a plain upward translate.
            matrices.translate(
                    (float) ((1.0F - scale) * anchor.x),
                    (float) ((1.0F - scale) * (anchor.y + 0.5) + lineOffset),
                    (float) ((1.0F - scale) * anchor.z)
            );
            matrices.scale(scale, scale, scale);
            super.renderLabelIfPresent(player, Text.literal(lines[i]), matrices, vertexConsumers, light, tickDelta);
            matrices.pop();
        }
    }

    /** Whether vanilla is showing a below-name scoreboard score under this player's name. */
    private boolean playertagger$scoreShown(AbstractClientPlayerEntity player) {
        ScoreboardObjective objective = player.getScoreboard().getObjectiveForSlot(ScoreboardDisplaySlot.BELOW_NAME);
        return objective != null && this.dispatcher.getSquaredDistanceToCamera(player) < 100.0D;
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
