package com.aquip.playertagger.family.v1_21_2;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;

/**
 * Duck interface implemented on {@code PlayerEntityRenderer} by mixin, so the
 * LivingEntityRenderer hook (which draws the local player's own tag — vanilla never
 * calls the label routine for the camera entity) can reach the tag drawer that lives
 * in the PlayerEntityRenderer mixin.
 */
public interface PlayertaggerTagRenderer {

    void playertagger$drawTag(PlayerEntityRenderState state, MatrixStack matrices,
                              VertexConsumerProvider vertexConsumers, int light);
}
