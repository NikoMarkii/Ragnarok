package com.niko.ragnarok.entity.geckolib_entity.model;

import com.niko.ragnarok.Ragnarok;
import com.niko.ragnarok.entity.geckolib_entity.Costom.Boss.MetalGeneralEntity;
import com.niko.ragnarok.entity.geckolib_entity.Costom.GaleosEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

public class MetalGeneralModel extends GeoModel<MetalGeneralEntity> {
    @Override public ResourceLocation getModelResource(MetalGeneralEntity entity) { return ResourceLocation.fromNamespaceAndPath(Ragnarok.MOD_ID, "geo/metal_general.geo.json"); }
    @Override public ResourceLocation getTextureResource(MetalGeneralEntity entity) { return ResourceLocation.fromNamespaceAndPath(Ragnarok.MOD_ID, "textures/entity/metal_general.png"); }
    @Override public ResourceLocation getAnimationResource(MetalGeneralEntity entity) { return ResourceLocation.fromNamespaceAndPath(Ragnarok.MOD_ID, "animations/metal_general.animation.json"); }

    @Override
    public void setCustomAnimations(MetalGeneralEntity metalGeneralEntity, long instanceId, AnimationState<MetalGeneralEntity> animationState) {
        super.setCustomAnimations(metalGeneralEntity, instanceId, animationState);

        CoreGeoBone head = getAnimationProcessor().getBone("head");

        if (head != null) {
            EntityModelData entityData = animationState.getData(DataTickets.ENTITY_MODEL_DATA);

            if (metalGeneralEntity.isAlive()) {
                head.setRotX(entityData.headPitch() * ((float) Math.PI / 180F));
                head.setRotY(entityData.netHeadYaw() * ((float) Math.PI / 180F));
            }
        }
    }
}
