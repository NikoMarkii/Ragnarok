package com.niko.ragnarok.entity.others;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.niko.ragnarok.entity.geckolib_entity.Costom.Boss.MetalGeneralEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Matches the Ender Soldier and Volcanic Serpent beam pattern: animated geo-bone origins plus server ray damage. */
public final class MetalGeneralBeam {
    public static final int START_TICK = 20;
    public static final int BACKPACK_END_TICK = 35;
    public static final int WAIST_END_TICK = 30;
    public static final int MOBILE_START_TICK = 5;
    public static final int MOBILE_END_TICK = 10;
    public static final int DAMAGE_INTERVAL = 5;
    public static final double RANGE = 32.0D;
    public static final double RADIUS = 0.9D;
    public static final double VISUAL_RADIUS = 1.0D;
    private static final Map<String, JsonObject> BONES = loadBones();
    private static final Map<String, JsonObject> ANIMATIONS = loadAnimations();
    private MetalGeneralBeam() {}

    public static boolean isFiring(MetalGeneralEntity entity) {
        return isFiring(entity.getAction(), entity.getActionTick());
    }
    public static boolean isFiring(MetalGeneralEntity.Action action, int tick) {
        return (isBackpack(action) && tick >= START_TICK && tick < BACKPACK_END_TICK)
                || (isWaist(action) && tick >= START_TICK && tick < WAIST_END_TICK);
    }
    public static boolean isBackpack(MetalGeneralEntity.Action a) { return a == MetalGeneralEntity.Action.BACKPACK_FIRE || a == MetalGeneralEntity.Action.FULL_BURST; }
    public static boolean isWaist(MetalGeneralEntity.Action a) { return a == MetalGeneralEntity.Action.WAIST_LEFT || a == MetalGeneralEntity.Action.WAIST_RIGHT || a == MetalGeneralEntity.Action.WAIST_PAIR || a == MetalGeneralEntity.Action.FULL_BURST; }
    public static List<String> emitters(MetalGeneralEntity.Action a) {
        return switch (a) {
            case BACKPACK_FIRE -> List.of("beam1", "beam2");
            case WAIST_LEFT -> List.of("beam3");
            case WAIST_RIGHT -> List.of("beam4");
            case WAIST_PAIR -> List.of("beam3", "beam4");
            case FULL_BURST -> List.of("beam1", "beam2", "beam3", "beam4");
            default -> List.of();
        };
    }
    public static Vec3 origin(MetalGeneralEntity entity, String emitter, int tick) {
        String baseAnimation = animationName(entity.getAction());
        if (baseAnimation.isEmpty()) baseAnimation = entity.getMovementAnimationName();
        return origin(entity, emitter, tick, baseAnimation, null);
    }
    public static Vec3 mobileOrigin(MetalGeneralEntity entity, String emitter, int tick, String weaponAnimation) {
        return origin(entity, emitter, tick, entity.getMovementAnimationName(), weaponAnimation);
    }
    public static Vec3 boneOrigin(MetalGeneralEntity entity, String boneName, int tick, String animationName) {
        return origin(entity, boneName, tick, animationName, null);
    }
    private static Vec3 origin(MetalGeneralEntity entity, String emitter, int tick,
                               String baseAnimationName, String weaponAnimationName) {
        JsonObject bone = BONES.get(emitter);
        if (bone == null) return entity.position().add(0, entity.getBbHeight() * .55D, 0);
        List<JsonObject> chain = new ArrayList<>();
        String name = emitter;
        while (name != null && chain.size() <= BONES.size()) {
            JsonObject current = BONES.get(name);
            if (current == null) break;
            chain.add(current);
            name = current.has("parent") ? current.get("parent").getAsString() : null;
        }
        Collections.reverse(chain);
        JsonObject animation = ANIMATIONS.get(baseAnimationName);
        JsonObject weaponAnimation = weaponAnimationName == null ? null : ANIMATIONS.get(weaponAnimationName);
        Matrix4f transform = new Matrix4f().rotateY((float)Math.toRadians(180.0F - entity.yBodyRot)).translate(0, .01F, 0);
        double time = tick / 20.0D;
        for (JsonObject b : chain) {
            String boneName = b.get("name").getAsString();
            JsonObject channel = weaponAnimation != null && weaponAnimation.has(boneName)
                    ? weaponAnimation.getAsJsonObject(boneName)
                    : animation != null && animation.has(boneName) ? animation.getAsJsonObject(boneName) : null;
            Vec3 pivot = vector(b.get("pivot"), Vec3.ZERO).multiply(-1, 1, 1).scale(1.0D / 16.0D);
            Vec3 rotation = vector(b.get("rotation"), Vec3.ZERO).add(sample(channel, "rotation", time, Vec3.ZERO));
            Vec3 position = sample(channel, "position", time, Vec3.ZERO).multiply(-1, 1, 1).scale(1.0D / 16.0D);
            Vec3 scale = sample(channel, "scale", time, new Vec3(1, 1, 1));
            transform.translate((float)position.x,(float)position.y,(float)position.z)
                    .translate((float)pivot.x,(float)pivot.y,(float)pivot.z)
                    .rotateZ((float)Math.toRadians(rotation.z)).rotateY((float)Math.toRadians(-rotation.y)).rotateX((float)Math.toRadians(-rotation.x))
                    .scale((float)scale.x,(float)scale.y,(float)scale.z)
                    .translate((float)-pivot.x,(float)-pivot.y,(float)-pivot.z);
        }
        Vec3 pivot = vector(bone.get("pivot"), Vec3.ZERO).multiply(-1, 1, 1).scale(1.0D / 16.0D);
        Vector3f local = transform.transformPosition(pivot.toVector3f());
        return entity.position().add(local.x, local.y, local.z);
    }
    private static String animationName(MetalGeneralEntity.Action a) { return switch (a) {
        case BACKPACK_FIRE -> "backpack_fire"; case WAIST_LEFT -> "waist_left_fire"; case WAIST_RIGHT -> "waist_right_fire";
        case WAIST_PAIR -> "waist_pair_fire"; case FULL_BURST -> "full_burst"; default -> "";
    }; }
    private static Vec3 sample(JsonObject channels, String name, double time, Vec3 fallback) {
        if (channels == null || !channels.has(name)) return fallback;
        JsonElement values = channels.get(name);
        if (!values.isJsonObject() || values.getAsJsonObject().has("vector")) return vector(values, fallback);
        NavigableMap<Double, JsonElement> frames = new TreeMap<>();
        values.getAsJsonObject().entrySet().forEach(e -> frames.put(Double.parseDouble(e.getKey()), e.getValue()));
        if (frames.isEmpty()) return fallback;
        var lo = frames.floorEntry(time); var hi = frames.higherEntry(time);
        if (lo == null) return vector(frames.firstEntry().getValue(), fallback);
        Vec3 start = vector(lo.getValue(), fallback);
        if (hi == null) return start;
        Vec3 end = vector(hi.getValue(), fallback); double t = (time - lo.getKey()) / (hi.getKey() - lo.getKey());
        JsonElement frame = hi.getValue();
        if (!(frame.isJsonObject() && frame.getAsJsonObject().has("lerp_mode") && frame.getAsJsonObject().get("lerp_mode").getAsString().equals("catmullrom"))) return start.lerp(end, t);
        var prev = frames.lowerEntry(lo.getKey()); var next = frames.higherEntry(hi.getKey());
        Vec3 p = prev == null ? start : vector(prev.getValue(), fallback), n = next == null ? end : vector(next.getValue(), fallback);
        return start.scale(2).add(end.subtract(p).scale(t)).add(p.scale(2).subtract(start.scale(5)).add(end.scale(4)).subtract(n).scale(t*t))
                .add(start.scale(3).subtract(p).subtract(end.scale(3)).add(n).scale(t*t*t)).scale(.5D);
    }
    private static Vec3 vector(JsonElement e, Vec3 fallback) {
        if (e == null) return fallback;
        if (e.isJsonObject()) { JsonObject o=e.getAsJsonObject(); return vector(o.has("post")?o.get("post"):o.get("vector"),fallback); }
        if (e.isJsonPrimitive()) { double n=e.getAsDouble(); return new Vec3(n,n,n); }
        var a=e.getAsJsonArray(); return new Vec3(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());
    }
    private static Map<String, JsonObject> loadBones() {
        JsonObject geo = read("geo/metal_general.geo.json").getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        Map<String,JsonObject> result=new HashMap<>(); for(JsonElement e:geo.getAsJsonArray("bones")){JsonObject b=e.getAsJsonObject();result.put(b.get("name").getAsString(),b);} return Map.copyOf(result);
    }
    private static Map<String, JsonObject> loadAnimations() {
        JsonObject source=read("animations/metal_general.animation.json").getAsJsonObject("animations"); Map<String,JsonObject> result=new HashMap<>();
        for(String name:List.of("idle","walk","boost_forward","boost_left","boost_right","boost_back","beam1","beam2",
                "backpack_fire","waist_left_fire","waist_right_fire","waist_pair_fire","full_burst")) result.put(name,source.getAsJsonObject(name).getAsJsonObject("bones"));
        return Map.copyOf(result);
    }
    private static JsonObject read(String path) {
        try(InputStream in=MetalGeneralBeam.class.getResourceAsStream("/assets/ragnarok/"+path)) {
            if(in==null) throw new IllegalStateException("Missing Metal General beam resource: "+path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch(Exception e) { throw new IllegalStateException("Could not read Metal General beam resource: "+path,e); }
    }
}
