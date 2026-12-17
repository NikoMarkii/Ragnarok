package com.niko.ragnarok.entity.geckolib_entity.model.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.niko.ragnarok.Ragnarok;
import com.niko.ragnarok.entity.geckolib_entity.Costom.Boss.MetalGeneralEntity;
import com.niko.ragnarok.entity.geckolib_entity.model.MetalGeneralModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

public class MetalGeneralRenderer extends GeoEntityRenderer<MetalGeneralEntity> {
    public MetalGeneralRenderer(EntityRendererProvider.Context context) {
        super(context, new MetalGeneralModel());
        this.shadowRadius = 1.5F;
        addRenderLayer(new MetalGeneralBeamLayer(this));
        addRenderLayer(new GlowLayer(this));
    }

    private static class GlowLayer extends GeoRenderLayer<MetalGeneralEntity> {
        private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath(Ragnarok.MOD_ID, "textures/entity/metal_general_glow.png");
        GlowLayer(GeoEntityRenderer<MetalGeneralEntity> renderer) { super(renderer); }
        @Override public void render(PoseStack poseStack, MetalGeneralEntity entity, BakedGeoModel model, RenderType renderType,
                MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
            if (entity.isInvisible()) return;
            RenderType type = RenderType.eyes(GLOW);
            getRenderer().reRender(model, poseStack, buffers, entity, type, buffers.getBuffer(type), partialTick,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        }
    }
}
