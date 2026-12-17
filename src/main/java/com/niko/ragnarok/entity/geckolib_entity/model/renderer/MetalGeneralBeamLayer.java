package com.niko.ragnarok.entity.geckolib_entity.model.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.niko.ragnarok.entity.geckolib_entity.Costom.Boss.MetalGeneralEntity;
import com.niko.ragnarok.entity.others.MetalGeneralBeam;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.RenderUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Thick continuous rays rendered from beam1..beam4, matching the other boss beam layers. */
public class MetalGeneralBeamLayer extends GeoRenderLayer<MetalGeneralEntity> {
    private static final int SIDES = 16;
    public MetalGeneralBeamLayer(GeoEntityRenderer<MetalGeneralEntity> renderer) { super(renderer); }
    @Override public void render(PoseStack poseStack, MetalGeneralEntity entity, BakedGeoModel model,
            RenderType renderType, MultiBufferSource buffers, VertexConsumer buffer,
            float partialTick, int packedLight, int packedOverlay) {
        if ((!entity.isFiringBeam() && !entity.isFiringMobileBeam()) || entity.isInvisible()) return;
        Vec3 direction = entity.getBeamDirection();
        if (direction.lengthSqr() < 1.0E-8D) return;
        Vec3 ref = Math.abs(direction.y) > .95D ? new Vec3(1,0,0) : new Vec3(0,1,0);
        Vec3 side = direction.cross(ref).normalize(), up = direction.cross(side).normalize();
        VertexConsumer vertices = buffers.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        if (entity.isFiringBeam()) {
            int tick = entity.getActionTick();
            int endTick = MetalGeneralBeam.isBackpack(entity.getAction())
                    ? MetalGeneralBeam.BACKPACK_END_TICK : MetalGeneralBeam.WAIST_END_TICK;
            float age = tick + partialTick;
            float envelope = Mth.clamp(Math.min((age - MetalGeneralBeam.START_TICK + 1.0F) / 3.0F,
                    (endTick - age) / 4.0F), 0.0F, 1.0F);
            drawEmitters(entity, model, vertices, matrix, partialTick, direction, side, up,
                    MetalGeneralBeam.emitters(entity.getAction()), envelope, age);
        }
        if (entity.isFiringMobileBeam()) {
            int leftTick = entity.getMobileLeftTick();
            int rightTick = entity.getMobileRightTick();
            boolean leftFiring = MetalGeneralEntity.isMobileFiringTick(leftTick);
            int activeTick = leftFiring ? leftTick : rightTick;
            float age = activeTick + partialTick;
            float envelope = Mth.clamp(Math.min((age - MetalGeneralBeam.MOBILE_START_TICK + 1.0F) / 1.5F,
                    (MetalGeneralBeam.MOBILE_END_TICK - age) / 1.5F), 0.0F, 1.0F);
            List<String> mobileEmitter = leftFiring
                    ? List.of("beam3") : List.of("beam4");
            drawEmitters(entity, model, vertices, matrix, partialTick, direction, side, up,
                    mobileEmitter, envelope, age);
        }
    }
    private static void drawEmitters(MetalGeneralEntity entity, BakedGeoModel model, VertexConsumer vertices,
            Matrix4f matrix, float partialTick, Vec3 direction, Vec3 side, Vec3 up,
            List<String> emitters, float envelope, float age) {
        double radius = MetalGeneralBeam.VISUAL_RADIUS * envelope * (0.95F + 0.05F * Mth.sin(age * 1.7F));
        for (String name : emitters) {
            GeoBone bone = model.getBone(name).orElse(null);
            if (bone == null) continue;
            Vec3 offset = boneOffset(entity, bone, partialTick);
            Vec3 origin = entity.getPosition(partialTick).add(offset);
            Vec3 end = entity.level().clip(new ClipContext(origin, origin.add(direction.scale(MetalGeneralBeam.RANGE)),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity)).getLocation();
            Vec3 displacement = end.subtract(origin);
            if (displacement.lengthSqr() < .0001D) continue;
            drawCylinder(vertices,matrix,offset,displacement,side,up,radius,.0F,.75F,1.0F,.3F*envelope);
            drawCylinder(vertices,matrix,offset,displacement,side,up,radius*.62D,.1F,.9F,1.0F,.55F*envelope);
            drawCylinder(vertices,matrix,offset,displacement,side,up,radius*.28D,.65F,1.0F,1.0F,.95F*envelope);
        }
    }
    private static Vec3 boneOffset(MetalGeneralEntity entity, GeoBone bone, float partialTick) {
        List<GeoBone> chain=new ArrayList<>(); for(GeoBone b=bone;b!=null;b=b.getParent()) chain.add(b); Collections.reverse(chain);
        PoseStack transform=new PoseStack(); float yaw=Mth.rotLerp(partialTick,entity.yBodyRotO,entity.yBodyRot);
        transform.mulPose(Axis.YP.rotationDegrees(180-yaw)); transform.translate(0,.01D,0);
        for(GeoBone b:chain) RenderUtils.prepMatrixForBone(transform,b);
        RenderUtils.translateToPivotPoint(transform,bone);
        Vector3f p=transform.last().pose().transformPosition(new Vector3f()); return new Vec3(p.x,p.y,p.z);
    }
    private static void drawCylinder(VertexConsumer v, Matrix4f m, Vec3 start, Vec3 delta, Vec3 side, Vec3 up,
                                     double r,float red,float green,float blue,float alpha) {
        Vec3 end=start.add(delta);
        for(int i=0;i<SIDES;i++) {
            double a=i*Math.PI*2/SIDES,b=(i+1)*Math.PI*2/SIDES;
            Vec3 p=side.scale(Math.cos(a)*r).add(up.scale(Math.sin(a)*r));
            Vec3 q=side.scale(Math.cos(b)*r).add(up.scale(Math.sin(b)*r));
            vertex(v,m,start.add(p),red,green,blue,alpha); vertex(v,m,end.add(p),red,green,blue,alpha);
            vertex(v,m,end.add(q),red,green,blue,alpha); vertex(v,m,start.add(q),red,green,blue,alpha);
            vertex(v,m,end,red,green,blue,alpha); vertex(v,m,end.add(q),red,green,blue,alpha);
            vertex(v,m,end.add(p),red,green,blue,alpha); vertex(v,m,end,red,green,blue,alpha);
        }
    }
    private static void vertex(VertexConsumer v,Matrix4f m,Vec3 p,float r,float g,float b,float a) {
        v.vertex(m,(float)p.x,(float)p.y,(float)p.z).color(r,g,b,a).endVertex();
    }
}
