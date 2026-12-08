package com.niko.ragnarok.entity.geckolib_entity.model.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.niko.ragnarok.entity.geckolib_entity.Costom.Boss.Volcanic_Serpent.VolcanicSerpentEntity;
import com.niko.ragnarok.entity.others.VolcanicSerpentBreath;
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

/** 第二形態の青くて太いビーム。EnderSoldierBeamLayer と同じ作りで、breath ボーンから描く */
public class VolcanicSerpentBeamLayer extends GeoRenderLayer<VolcanicSerpentEntity> {
    private static final int SIDES = 16;

    public VolcanicSerpentBeamLayer(GeoEntityRenderer<VolcanicSerpentEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, VolcanicSerpentEntity entity, BakedGeoModel model,
                       RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        if (!entity.isFiringBeam() || entity.isInvisible()) {
            return;
        }
        GeoBone breath = model.getBone("breath").orElse(null);
        if (breath == null) {
            return;
        }

        Matrix4f boneMatrix = breathMatrix(entity, breath, partialTick);
        Vector3f local = boneMatrix.transformPosition(new Vector3f());
        Vector3f forward = boneMatrix.transformDirection(0.0F, 0.0F, -1.0F, new Vector3f());
        if (forward.lengthSquared() < 1.0E-8F) {
            return;
        }
        forward.normalize();

        Vec3 offset = new Vec3(local.x, local.y, local.z);
        Vec3 direction = new Vec3(forward.x, forward.y, forward.z);
        Vec3 origin = entity.getPosition(partialTick).add(offset);
        Vec3 end = entity.level().clip(new ClipContext(origin,
                origin.add(direction.scale(VolcanicSerpentBreath.BEAM_RANGE)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity)).getLocation();
        Vec3 displacement = end.subtract(origin);
        double length = displacement.length();
        if (length < 0.001D) {
            return;
        }

        float age = entity.getBeamTick() + partialTick;
        float envelope = Mth.clamp(Math.min((age - VolcanicSerpentBreath.FIRE_START_TICK + 1.0F) / 3.0F,
                (VolcanicSerpentBreath.FIRE_END_TICK - age) / 4.0F), 0.0F, 1.0F);
        float pulse = 0.94F + 0.06F * Mth.sin(age * 1.6F);
        double radius = VolcanicSerpentBreath.BEAM_RADIUS * envelope * pulse;

        Vec3 reference = Math.abs(direction.y) > 0.95D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 side = direction.cross(reference).normalize();
        Vec3 up = direction.cross(side).normalize();

        VertexConsumer vertices = bufferSource.getBuffer(RenderType.lightning());
        Matrix4f matrix = poseStack.last().pose();
        // 外側ほど青く薄く、芯は白に近い青
        drawCylinder(vertices, matrix, offset, displacement, side, up, radius, 0.1F, 0.4F, 1.0F, 0.30F * envelope);
        drawCylinder(vertices, matrix, offset, displacement, side, up, radius * 0.7D, 0.25F, 0.65F, 1.0F, 0.50F * envelope);
        drawCylinder(vertices, matrix, offset, displacement, side, up, radius * 0.4D, 0.6F, 0.9F, 1.0F, 0.80F * envelope);
        drawCylinder(vertices, matrix, offset, displacement, side, up, radius * 0.18D, 0.95F, 1.0F, 1.0F, 0.95F * envelope);
    }

    /** breath ボーンまでの変換行列(entity原点基準・ワールド向き) */
    private static Matrix4f breathMatrix(VolcanicSerpentEntity entity, GeoBone breath, float partialTick) {
        List<GeoBone> chain = new ArrayList<>();
        for (GeoBone bone = breath; bone != null; bone = bone.getParent()) {
            chain.add(bone);
        }
        Collections.reverse(chain);
        PoseStack transform = new PoseStack();
        float bodyYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        transform.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
        transform.translate(0.0D, 0.01D, 0.0D);
        for (GeoBone bone : chain) {
            RenderUtils.prepMatrixForBone(transform, bone);
        }
        RenderUtils.translateToPivotPoint(transform, breath);
        return new Matrix4f(transform.last().pose());
    }

    private static void drawCylinder(VertexConsumer vertices, Matrix4f matrix, Vec3 start, Vec3 displacement,
                                     Vec3 side, Vec3 up, double radius, float red, float green, float blue, float alpha) {
        Vec3 end = start.add(displacement);
        for (int segment = 0; segment < SIDES; segment++) {
            double angle = segment * Math.PI * 2.0D / SIDES;
            double nextAngle = (segment + 1) * Math.PI * 2.0D / SIDES;
            Vec3 first = side.scale(Math.cos(angle) * radius).add(up.scale(Math.sin(angle) * radius));
            Vec3 second = side.scale(Math.cos(nextAngle) * radius).add(up.scale(Math.sin(nextAngle) * radius));
            vertex(vertices, matrix, start.add(first), red, green, blue, alpha);
            vertex(vertices, matrix, end.add(first), red, green, blue, alpha);
            vertex(vertices, matrix, end.add(second), red, green, blue, alpha);
            vertex(vertices, matrix, start.add(second), red, green, blue, alpha);
            vertex(vertices, matrix, end, red, green, blue, alpha);
            vertex(vertices, matrix, end.add(second), red, green, blue, alpha);
            vertex(vertices, matrix, end.add(first), red, green, blue, alpha);
            vertex(vertices, matrix, end, red, green, blue, alpha);
        }
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, Vec3 position,
                               float red, float green, float blue, float alpha) {
        vertices.vertex(matrix, (float) position.x, (float) position.y, (float) position.z)
                .color(red, green, blue, alpha).endVertex();
    }
}
