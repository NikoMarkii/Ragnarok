package com.niko.ragnarok.entity.others;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.niko.ragnarok.entity.geckolib_entity.Costom.Boss.Volcanic_Serpent.VolcanicSerpentEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * ヴォルカニックサーペントのブレス/ビームの発射位置(breath ボーン)をサーバー側で求めるクラス。
 * EnderSoldierBeam と同じ方式で、geo.json の階層(all -> head -> breath)と
 * attack2 アニメーションを起動時に焼き込んでおく。
 *
 * head ボーンの X/Y 回転は VolcanicSerpentHeadModel が実行時に上書きするため、
 * 焼き込みは「head の回転直前」と「head の回転直後」の2つの行列に分け、
 * 実行時に現在の頭の向きを間に挟んで合成する。
 */
public final class VolcanicSerpentBreath {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** attack2 の中で噴射を開始/停止する tick と、アニメーション全体の長さ */
    public static final int FIRE_START_TICK = 10;
    public static final int FIRE_END_TICK = 50;
    public static final int TOTAL_TICKS = 60;

    public static final double BREATH_RANGE = 16.0D;

    // ── 第二形態のビーム ──
    public static final double BEAM_RANGE = 32.0D;
    public static final double BEAM_RADIUS = 1.4D;
    public static final int BEAM_DAMAGE_INTERVAL = 5;
    public static final float BEAM_DAMAGE_SCALE = 0.6F;     // ATTACK_DAMAGE に対する倍率
    public static final float BEAM_TURN_DEGREES = 1.8F;     // 発射中の旋回速度(deg/tick)

    // ── 第二形態の弱体化(ブレス・ビーム共通) ──
    public static final int DEBUFF_DURATION = 160;
    public static final int WEAKNESS_AMPLIFIER = 1;
    public static final int SLOWNESS_AMPLIFIER = 1;

    private static final Baked BAKED = bake();

    private VolcanicSerpentBreath() {
    }

    private record Pose(Matrix4f pre, Matrix4f post, float headRotZ) {
    }

    private record Baked(Pose[] poses, Vector3f pivot) {
    }

    /** breath ボーンのワールド座標 */
    public static Vec3 origin(VolcanicSerpentEntity entity, int tick) {
        Vector3f p = transform(entity, tick).transformPosition(new Vector3f(BAKED.pivot()));
        return entity.position().add(p.x, p.y, p.z);
    }

    /** breath ボーンが向いている方向(正規化済み) */
    public static Vec3 direction(VolcanicSerpentEntity entity, int tick) {
        Vector3f d = transform(entity, tick).transformDirection(0.0F, 0.0F, -1.0F, new Vector3f());
        if (d.lengthSquared() < 1.0E-8F) {
            return Vec3.directionFromRotation(entity.getXRot(), entity.getYRot());
        }
        d.normalize();
        return new Vec3(d.x, d.y, d.z);
    }

    private static Matrix4f transform(VolcanicSerpentEntity entity, int tick) {
        Pose pose = BAKED.poses()[Mth.clamp(tick, 0, BAKED.poses().length - 1)];
        // VolcanicSerpentHeadModel と同じ: GeckoLib の EntityModelData は符号が反転している
        float netHeadYaw = Mth.wrapDegrees(entity.yHeadRot - entity.yBodyRot);
        float headYaw = Mth.clamp(-netHeadYaw, -45.0F, 45.0F) * Mth.DEG_TO_RAD;
        float headPitch = Mth.clamp(-entity.getXRot(), -70.0F, 70.0F) * Mth.DEG_TO_RAD;
        return new Matrix4f()
                .rotateY((float) Math.toRadians(180.0F - entity.yBodyRot))
                .mul(pose.pre())
                .rotateZ(pose.headRotZ())
                .rotateY(headYaw)
                .rotateX(headPitch)
                .mul(pose.post());
    }

    // --------------------------------------------------
    // 焼き込み
    // --------------------------------------------------

    private static Baked bake() {
        JsonObject geometry = readResource("geo/volcanic_serpent.geo.json")
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        try {
            JsonObject bones = readResource("animations/volcanic_serpent.animation.json")
                    .getAsJsonObject("animations").getAsJsonObject("attack2").getAsJsonObject("bones");
            return bake(geometry, bones);
        } catch (RuntimeException exception) {
            // アニメが読めなくても、アニメなしの位置で動くようにしておく
            LOGGER.warn("Could not bake volcanic serpent attack2 animation, using the static breath bone position", exception);
            return bake(geometry, new JsonObject());
        }
    }

    private static Baked bake(JsonObject geometry, JsonObject animation) {
        Map<String, JsonObject> bones = new HashMap<>();
        for (JsonElement element : geometry.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            bones.put(bone.get("name").getAsString(), bone);
        }
        List<JsonObject> chain = new ArrayList<>();
        String name = "breath";
        while (name != null) {
            JsonObject bone = bones.get(name);
            if (bone == null || chain.size() >= bones.size()) {
                throw new IllegalStateException("Invalid volcanic serpent breath bone hierarchy: " + name);
            }
            chain.add(bone);
            name = bone.has("parent") ? bone.get("parent").getAsString() : null;
        }
        Collections.reverse(chain);

        Vec3 pivotVec = vector(bones.get("breath").get("pivot"), Vec3.ZERO).multiply(-1, 1, 1).scale(1.0D / 16.0D);
        Vector3f breathPivot = pivotVec.toVector3f();

        Pose[] poses = new Pose[TOTAL_TICKS + 1];
        for (int tick = 0; tick < poses.length; tick++) {
            double seconds = tick / 20.0D;
            Matrix4f pre = new Matrix4f().translate(0.0F, 0.01F, 0.0F);
            Matrix4f post = new Matrix4f();
            float headRotZ = 0.0F;
            boolean afterHead = false;

            for (JsonObject bone : chain) {
                String boneName = bone.get("name").getAsString();
                JsonObject channels = animation.has(boneName) && animation.get(boneName).isJsonObject()
                        ? animation.getAsJsonObject(boneName) : null;
                Vec3 pivot = vector(bone.get("pivot"), Vec3.ZERO).multiply(-1, 1, 1).scale(1.0D / 16.0D);
                Vec3 rotation = vector(bone.get("rotation"), Vec3.ZERO)
                        .add(sample(channels, "rotation", seconds, Vec3.ZERO));
                Vec3 offset = sample(channels, "position", seconds, Vec3.ZERO).multiply(-1, 1, 1).scale(1.0D / 16.0D);
                Vec3 scale = sample(channels, "scale", seconds, new Vec3(1, 1, 1));

                if (boneName.equals("head")) {
                    // 回転(X/Y)は実行時に挟むので、ここでは平行移動までを pre に、拡大縮小以降を post に入れる
                    pre.translate((float) offset.x, (float) offset.y, (float) offset.z)
                            .translate((float) pivot.x, (float) pivot.y, (float) pivot.z);
                    headRotZ = (float) Math.toRadians(rotation.z);
                    post.scale((float) scale.x, (float) scale.y, (float) scale.z)
                            .translate((float) -pivot.x, (float) -pivot.y, (float) -pivot.z);
                    afterHead = true;
                } else {
                    Matrix4f target = afterHead ? post : pre;
                    target.translate((float) offset.x, (float) offset.y, (float) offset.z)
                            .translate((float) pivot.x, (float) pivot.y, (float) pivot.z)
                            .rotateZ((float) Math.toRadians(rotation.z))
                            .rotateY((float) Math.toRadians(-rotation.y))
                            .rotateX((float) Math.toRadians(-rotation.x))
                            .scale((float) scale.x, (float) scale.y, (float) scale.z)
                            .translate((float) -pivot.x, (float) -pivot.y, (float) -pivot.z);
                }
            }
            poses[tick] = new Pose(pre, post, headRotZ);
        }
        return new Baked(poses, breathPivot);
    }

    // EnderSoldierBeam と同じキーフレーム補間
    private static Vec3 sample(JsonObject channels, String channel, double time, Vec3 fallback) {
        if (channels == null || !channels.has(channel)) {
            return fallback;
        }
        JsonElement values = channels.get(channel);
        if (!values.isJsonObject() || values.getAsJsonObject().has("vector")) {
            return vector(values, fallback);
        }
        NavigableMap<Double, JsonElement> frames = new TreeMap<>();
        values.getAsJsonObject().entrySet().forEach(entry -> frames.put(Double.parseDouble(entry.getKey()), entry.getValue()));
        if (frames.isEmpty()) {
            return fallback;
        }
        var lower = frames.floorEntry(time);
        var upper = frames.higherEntry(time);
        if (lower == null) {
            return vector(frames.firstEntry().getValue(), fallback);
        }
        Vec3 start = vector(lower.getValue(), fallback);
        if (upper == null) {
            return start;
        }
        Vec3 end = vector(upper.getValue(), fallback);
        double progress = (time - lower.getKey()) / (upper.getKey() - lower.getKey());
        JsonElement frame = upper.getValue();
        boolean smooth = frame.isJsonObject() && frame.getAsJsonObject().has("lerp_mode")
                && frame.getAsJsonObject().get("lerp_mode").getAsString().equals("catmullrom");
        if (!smooth) {
            return start.lerp(end, progress);
        }
        var previous = frames.lowerEntry(lower.getKey());
        var next = frames.higherEntry(upper.getKey());
        Vec3 before = previous == null ? start : vector(previous.getValue(), fallback);
        Vec3 after = next == null ? end : vector(next.getValue(), fallback);
        return start.scale(2).add(end.subtract(before).scale(progress))
                .add(before.scale(2).subtract(start.scale(5)).add(end.scale(4)).subtract(after).scale(progress * progress))
                .add(start.scale(3).subtract(before).subtract(end.scale(3)).add(after).scale(progress * progress * progress))
                .scale(0.5D);
    }

    private static Vec3 vector(JsonElement value, Vec3 fallback) {
        if (value == null) {
            return fallback;
        }
        if (value.isJsonObject()) {
            JsonObject object = value.getAsJsonObject();
            return vector(object.has("post") ? object.get("post") : object.get("vector"), fallback);
        }
        if (value.isJsonPrimitive()) {
            double scalar = value.getAsDouble();
            return new Vec3(scalar, scalar, scalar);
        }
        var components = value.getAsJsonArray();
        return new Vec3(components.get(0).getAsDouble(), components.get(1).getAsDouble(), components.get(2).getAsDouble());
    }

    private static JsonObject readResource(String path) {
        try (InputStream stream = VolcanicSerpentBreath.class.getResourceAsStream("/assets/ragnarok/" + path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing volcanic serpent resource: " + path);
            }
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read volcanic serpent resource: " + path, exception);
        }
    }
}
