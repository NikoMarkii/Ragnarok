package com.niko.ragnarok.entity.geckolib_entity.model.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.niko.ragnarok.Ragnarok;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * ウォーデンのように、ゆっくり滑らかに明滅する発光レイヤー。
 * 第一形態は volcanic_serpent_glow.png(オレンジ)、第二形態は volcanic_serpent_glow2.png(青)。
 * 頭と胴体・尻尾の両方で使い回せるようにジェネリックにしてある。
 */
public class VolcanicSerpentGlowLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {
    private static final ResourceLocation GLOW_PHASE_ONE =
            ResourceLocation.fromNamespaceAndPath(Ragnarok.MOD_ID, "textures/entity/volcanic_serpent_glow.png");
    private static final ResourceLocation GLOW_PHASE_TWO =
            ResourceLocation.fromNamespaceAndPath(Ragnarok.MOD_ID, "textures/entity/volcanic_serpent_glow2.png");

    /** 明滅の速さ(rad/tick)。0.07 で約4.5秒周期 */
    private static final float PULSE_SPEED = 0.07F;
    /** 一番暗い時の不透明度(1.0が最大) */
    private static final float MIN_ALPHA = 0.3F;
    /** 体の節ごとの位相のずれ。明滅が頭から尻尾へ流れるように見える */
    private static final float SEGMENT_PHASE = 0.45F;

    private final Predicate<T> phaseTwo;
    private final ToIntFunction<T> segmentIndex;

    public VolcanicSerpentGlowLayer(GeoEntityRenderer<T> renderer, Predicate<T> phaseTwo, ToIntFunction<T> segmentIndex) {
        super(renderer);
        this.phaseTwo = phaseTwo;
        this.segmentIndex = segmentIndex;
    }

    @Override
    public void render(PoseStack poseStack, T animatable, BakedGeoModel bakedModel, RenderType renderType,
                       MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        if (animatable.isInvisible()) {
            return;
        }
        ResourceLocation texture = this.phaseTwo.test(animatable) ? GLOW_PHASE_TWO : GLOW_PHASE_ONE;
        RenderType glowType = RenderType.entityTranslucentEmissive(texture);

        float time = animatable.tickCount + partialTick;
        float wave = 0.5F + 0.5F * Mth.sin(time * PULSE_SPEED - (this.segmentIndex.applyAsInt(animatable) + 1) * SEGMENT_PHASE);
        float alpha = Mth.lerp(wave, MIN_ALPHA, 1.0F);

        getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, glowType,
                bufferSource.getBuffer(glowType), partialTick,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, alpha);
    }
}
