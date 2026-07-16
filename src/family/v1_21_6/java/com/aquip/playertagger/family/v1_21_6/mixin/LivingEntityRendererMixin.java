package com.aquip.playertagger.family.v1_21_6.mixin;

import com.aquip.playertagger.family.v1_21_6.PlayertaggerTagRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the local player's own tag above their head. Vanilla never calls
 * {@code renderLabelIfPresent} for the camera entity (its {@code displayName} stays
 * null), so the PlayerEntityRenderer label hook never fires for "me". The
 * updateRenderState hook fills in {@code nameLabelPos} for the self player when the
 * "show my tag" option is on — vanilla always pairs {@code nameLabelPos} with
 * {@code displayName}, so a position without a name is the self-tag marker this hook
 * picks up after the model has rendered.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            at = @At("TAIL"))
    private void playertagger$renderSelfTag(LivingEntityRenderState state, MatrixStack matrices,
                                            VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        if (!(state instanceof PlayerEntityRenderState playerState)) {
            return;
        }
        if (!((Object) this instanceof PlayertaggerTagRenderer renderer)) {
            return;
        }
        if (playerState.displayName != null || playerState.nameLabelPos == null) {
            return;
        }
        renderer.playertagger$drawTag(playerState, matrices, vertexConsumers, light);
    }
}
