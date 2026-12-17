package com.niko.ragnarok.entity.geckolib_entity.Costom.Boss;

import com.niko.ragnarok.entity.Boss_Monster;
import com.niko.ragnarok.entity.others.MetalGeneralBeam;
import com.niko.ragnarok.entity.others.CPU.BossCpuAction;
import com.niko.ragnarok.entity.others.CPU.BossCpuActionSpec;
import com.niko.ragnarok.entity.others.CPU.BossCpuPrediction;
import com.niko.ragnarok.entity.others.CPU.BossCpuAdapter;
import com.niko.ragnarok.entity.others.CPU.BossCpuController;
import com.niko.ragnarok.entity.others.CPU.BossCpuMovementSystem;
import com.niko.ragnarok.entity.others.CPU.BossCpuProfile;
import com.niko.ragnarok.entity.others.CPU.BossCpuResourceSystem;
import com.niko.ragnarok.entity.others.CPU.BossCpuSituation;
import com.niko.ragnarok.entity.others.CPU.BossCpuWanderSystem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.EnumSet;
import java.util.Set;
import org.joml.Vector3f;

/** Server-authoritative combat state machine: only one movement/attack state may own a tick. */
public class MetalGeneralEntity extends Boss_Monster implements GeoEntity {
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(MetalGeneralEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION_TICK = SynchedEntityData.defineId(MetalGeneralEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOBILE_LEFT_TICK = SynchedEntityData.defineId(MetalGeneralEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOBILE_RIGHT_TICK = SynchedEntityData.defineId(MetalGeneralEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> BEAM_DIRECTION = SynchedEntityData.defineId(MetalGeneralEntity.class, EntityDataSerializers.VECTOR3);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("death");
    private static final double PREFERRED_RANGE = 16.0D;
    private static final double MELEE_RANGE = 14.0D;
    private static final double BOOST_ENGAGE_RANGE = 14.0D;
    private static final double FAR_WEAPON_RANGE = 22.0D;


    private static final double STEP_DISTANCE = 10.0D;
    private static final double BACKSTEP_DISTANCE = 8.0D;
    private static final double STEP_DECAY = 0.87D;
    private static final int STEP_STARTUP_TICKS = 2;

    private static final double BD_TOP_SPEED = 0.85D;
    private static final double BD_HOMING = 0.08D;

    private static final int BOOST_END_TICKS = 15;
    private static final double BOOST_END_ANIMATION_SPEED = 10.0D / BOOST_END_TICKS;
    private static final int ANIMATION_TRANSITION_TICKS = 6;

    private static final double BD_ARC_ANGLE_DEG = 35.0D;
    private static final double BD_ARC_RANGE = 14.0D;
    private static final double ORBIT_SPEED = 0.16D;
    private static final double CPU_APPROACH_SPEED = 0.28D;
    private static final double CPU_MOVEMENT_RESPONSE = 0.22D;
    private static final double CPU_OBSTACLE_JUMP = 0.42D;
    private static final int CPU_OBSTACLE_BYPASS_TICKS = 18;
    /** Walks where it faces (forward-only walk animation); no more sideways sliding. */
    private static final BossCpuMovementSystem.Style CPU_MOVE_STYLE = BossCpuMovementSystem.Style.heading(7.0F, 0.15D);
    /** Idle patrol around the home anchor: radius, speed, turn rate, jump strength, pause range (ticks). */
    private static final BossCpuWanderSystem.Settings WANDER =
            new BossCpuWanderSystem.Settings(24.0D, 0.10D, 4.0F, CPU_OBSTACLE_JUMP, 40, 140);
    private static final double BACKSTEP_TRIGGER_RANGE = 3.5D;
    private static final int BOOST_STARTUP_TICKS = 2;
    private static final int BOOST_CAPACITY = 100;
    private static final int BOOST_DURATION_TICKS = 60;
    private static final int BOOST_COST_PER_TICK = 1;
    private static final int BOOST_RECOVERY_TICKS = 50;
    private static final int ATTACK_COOLDOWN_TICKS = 18;
    private static final int DODGE_COOLDOWN_TICKS = 24;
    private static final int DODGE_DURATION_TICKS = 40;
    private static final int DODGE_REACTION_RANGE = 14;
    private static final int PLAYER_RECOVERY_TICKS = 24;
    private static final int FAR_VOLLEYS_BEFORE_APPROACH = 2;
    private static final int BACKSTEP_DURATION_TICKS = 40;
    private static final int BACKSTEP_COOLDOWN_TICKS = 45;
    private static final int TARGET_RETALIATION_TICKS = 40;
    private static final BossCpuProfile CPU_PROFILE = new BossCpuProfile(
            PREFERRED_RANGE, MELEE_RANGE, 64.0D, 0.90D, 0.85D, 0.78D,
            0.75D, 0.40D, 0.90D, 0.60D, 0.18D, 100, BossCpuProfile.Difficulty.NORMAL);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final BossCpuResourceSystem cpuResources = new BossCpuResourceSystem(BOOST_CAPACITY);
    private final MetalGeneralCombatController combatController = new MetalGeneralCombatController();
    private Action action = Action.IDLE;
    private int actionTick, hurtMark;
    private int previousAnimationAction = -1;
    private int previousLeftShotTick = -1, previousRightShotTick = -1;

    public MetalGeneralEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 50;
        this.hurtMark = Integer.MIN_VALUE / 2;
    }

    @Override public void aiStep() {
        super.aiStep();
        if (!level().isClientSide && isAlive()) combatController.tick();
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide && isAlive() && isBoost(getAction())) spawnBoostEngineFlames();
    }

    private void spawnBoostEngineFlames() {
        Action current = getAction();
        String animation = current.animation;
        if (animation == null) return;

        Vec3 travel = getDeltaMovement().multiply(1.0D, 0.0D, 1.0D);
        if (travel.lengthSqr() < 1.0E-4D) {
            Vec3 forward = getLookAngle().multiply(1.0D, 0.0D, 1.0D).normalize();
            travel = switch (current) {
                case DODGE_LEFT -> new Vec3(-forward.z, 0.0D, forward.x);
                case DODGE_RIGHT -> new Vec3(forward.z, 0.0D, -forward.x);
                case BOOST_BACK -> forward.scale(-1.0D);
                default -> forward;
            };
        } else {
            travel = travel.normalize();
        }

        Vec3 exhaust = travel.scale(-0.18D).add(0.0D, -0.025D, 0.0D);
        int animationTick = getActionTick();
        for (String jet : List.of("jet1", "jet2", "jet3", "jet4", "jet5", "jet6")) {
            Vec3 origin = MetalGeneralBeam.boneOrigin(this, jet, animationTick, animation);
            level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, origin.x, origin.y, origin.z,
                    exhaust.x + random.nextGaussian() * 0.012D,
                    exhaust.y + random.nextGaussian() * 0.008D,
                    exhaust.z + random.nextGaussian() * 0.012D);
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 700)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.ATTACK_DAMAGE, 18)
                .add(Attributes.ARMOR, 20)
                .add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ACTION, 0);
        entityData.define(ACTION_TICK, 0);
        entityData.define(MOBILE_LEFT_TICK, -1);
        entityData.define(MOBILE_RIGHT_TICK, -1);
        entityData.define(BEAM_DIRECTION, new Vector3f(0, 0, 1));
    }
    @Override protected void registerGoals() {
        // Combat and target decisions are owned by BossCpuController; vanilla goals stay empty.
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof LivingEntity attacker
                && isCombatTarget(attacker)) {
            combatController.cpu.notifyDamage(attacker, amount);
            hurtMark = tickCount;
        }
        return hurt;
    }

    private static boolean isCombatTarget(LivingEntity candidate) {
        return candidate != null && candidate.isAlive()
                && (!(candidate instanceof Player player) || (!player.isCreative() && !player.isSpectator()));
    }

    private static boolean isAttack(Action a) { return a.ordinal() >= Action.SLASH_1.ordinal() && a.ordinal() <= Action.FULL_BURST.ordinal(); }
    private static boolean isBoost(Action a) { return a == Action.DODGE_LEFT || a == Action.DODGE_RIGHT || a == Action.BOOST_FORWARD || a == Action.BOOST_BACK; }
    private void setAction(Action next) {
        if (action == next) return;
        action = next;
        actionTick = 0;
        entityData.set(ACTION, next.ordinal());
        entityData.set(ACTION_TICK, 0);
    }
    public Action getAction() { int id = entityData.get(ACTION); return id >= 0 && id < Action.values().length ? Action.values()[id] : Action.IDLE; }
    public int getActionTick() { return entityData.get(ACTION_TICK); }
    public int getMobileLeftTick() { return entityData.get(MOBILE_LEFT_TICK); }
    public int getMobileRightTick() { return entityData.get(MOBILE_RIGHT_TICK); }
    public String getMovementAnimationName() {
        Action current = getAction();
        if (current.animation != null && isBoost(current)) return current.animation;
        return getDeltaMovement().horizontalDistanceSqr() > .01D ? "walk" : "idle";
    }
    public Vec3 getBeamDirection() { Vector3f d = entityData.get(BEAM_DIRECTION); return new Vec3(d.x, d.y, d.z).normalize(); }
    public boolean isFiringBeam() { return isAlive() && MetalGeneralBeam.isFiring(getAction(), entityData.get(ACTION_TICK)); }
    public boolean isFiringMobileBeam() {
        return isAlive() && (isMobileFiringTick(getMobileLeftTick()) || isMobileFiringTick(getMobileRightTick()));
    }
    public static boolean isMobileFiringTick(int tick) { return tick >= 5 && tick < 10; }
    public boolean isMobileBeamActive() { return getMobileLeftTick() >= 0 || getMobileRightTick() >= 0; }
    @Override public boolean isDeadOrDying() { return super.isDeadOrDying(); }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "locomotion", 6, state -> {
            state.getController().transitionLength(ANIMATION_TRANSITION_TICKS);
            Action current = getAction();
            if (!isAlive() || current == Action.DEATH) return PlayState.STOP;
            if (isAttack(current) || isBoost(current) || current == Action.BOOST_END || current == Action.RECOVER) {
                return state.setAndContinue(IDLE);
            }
            return state.setAndContinue(state.isMoving() ? WALK : IDLE);
        }));
        controllers.add(new AnimationController<>(this, "combat", 4, state -> {
            Action current = getAction();
            AnimationController<?> controller = state.getController();
            controller.transitionLength(ANIMATION_TRANSITION_TICKS);
            if (current == Action.DEATH || isDeadOrDying()) {
                if (previousAnimationAction != Action.DEATH.ordinal()) controller.forceAnimationReset();
                previousAnimationAction = Action.DEATH.ordinal();
                controller.setAnimationSpeed(1.0D);
                return state.setAndContinue(DEATH);
            }
            if (current.animation == null) {
                previousAnimationAction = -1;
                controller.setAnimationSpeed(1.0D);
                return PlayState.STOP;
            }
            if (previousAnimationAction != current.ordinal()) {
                controller.forceAnimationReset();
                previousAnimationAction = current.ordinal();
            }
            controller.setAnimationSpeed(current == Action.BOOST_END ? BOOST_END_ANIMATION_SPEED : 1.0D);
            RawAnimation combatAnimation = isBoost(current)
                    ? RawAnimation.begin().thenLoop(current.animation)
                    : RawAnimation.begin().thenPlay(current.animation);
            return state.setAndContinue(combatAnimation);
        }));
        controllers.add(new AnimationController<>(this, "mobile_left_weapon", 0, state -> {
            state.getController().transitionLength(ANIMATION_TRANSITION_TICKS);
            int tick = getMobileLeftTick();
            if (tick < 0) { previousLeftShotTick = -1; return PlayState.STOP; }
            if (previousLeftShotTick < 0) state.getController().forceAnimationReset();
            previousLeftShotTick = tick;
            return state.setAndContinue(RawAnimation.begin().thenPlay("beam1"));
        }));
        controllers.add(new AnimationController<>(this, "mobile_right_weapon", 0, state -> {
            state.getController().transitionLength(ANIMATION_TRANSITION_TICKS);
            int tick = getMobileRightTick();
            if (tick < 0) { previousRightShotTick = -1; return PlayState.STOP; }
            if (previousRightShotTick < 0) state.getController().forceAnimationReset();
            previousRightShotTick = tick;
            return state.setAndContinue(RawAnimation.begin().thenPlay("beam2"));
        }));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("MetalBoost", cpuResources.current());
        tag.putBoolean("MetalNeedsBoostRecovery", cpuResources.recoveryRequired());
        Vec3 home = combatController.wander.anchor();
        if (home != null) {
            tag.putDouble("MetalHomeX", home.x);
            tag.putDouble("MetalHomeY", home.y);
            tag.putDouble("MetalHomeZ", home.z);
        }
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        int boost = tag.contains("MetalBoost") ? tag.getInt("MetalBoost") : BOOST_CAPACITY;
        cpuResources.setCurrent(boost, tag.getBoolean("MetalNeedsBoostRecovery") || boost <= 0);
        if (tag.contains("MetalHomeX")) {
            combatController.wander.setAnchor(new Vec3(tag.getDouble("MetalHomeX"),
                    tag.getDouble("MetalHomeY"), tag.getDouble("MetalHomeZ")));
        }
    }

    public enum Action {
        IDLE(null), DODGE_LEFT("boost_left"), DODGE_RIGHT("boost_right"), BOOST_FORWARD("boost_forward"), BOOST_BACK("boost_back"), BOOST_END("boost_end"),
        SLASH_1("sword_slash_1"), SLASH_2("sword_slash_2"), SLASH_3("sword_slash_3"), BACKPACK_FIRE("backpack_fire"), WAIST_LEFT("waist_left_fire"), WAIST_RIGHT("waist_right_fire"), WAIST_PAIR("waist_pair_fire"), FULL_BURST("full_burst"), RECOVER(null), DEATH("death");
        final String animation; Action(String animation) { this.animation = animation; }
    }

    /** Boss-specific ability adapter for the shared CPU controller. */
    private final class MetalGeneralCombatController implements BossCpuAdapter {
        private int actionDuration;
        private int meleeComboStep = 1;
        private int rangeBand = -1;
        private int volleysAtRange;
        private boolean hitThisSwing;
        private boolean enraged;
        private boolean nextWaistLeft = true;
        private boolean swingConnected;
        private boolean cautious;
        private int bdArcSide = 1;
        private float dodgeFacing;
        private Vec3 boostDir = Vec3.ZERO;
        private double boostPeak;
        private double boostSpeedCurrent;
        private double boostEndInitialSpeed;
        private final BossCpuController cpu = new BossCpuController();
        private final BossCpuMovementSystem movement = new BossCpuMovementSystem();
        private final BossCpuWanderSystem wander = new BossCpuWanderSystem();
        private int phase;
        private BossCpuPrediction prediction = BossCpuPrediction.NONE;
        private boolean beamHitTarget;

        @Override public net.minecraft.world.entity.Mob owner() { return MetalGeneralEntity.this; }
        @Override public BossCpuProfile profile() { return CPU_PROFILE; }
        @Override public LivingEntity currentTarget() { return getTarget(); }
        @Override public void setTarget(LivingEntity target) { MetalGeneralEntity.this.setTarget(target); }
        @Override public LivingEntity recentAttacker() {
            return tickCount - hurtMark <= TARGET_RETALIATION_TICKS ? getLastHurtByMob() : null;
        }
        @Override public java.util.function.Predicate<LivingEntity> targetable() {
            return candidate -> isCombatTarget(candidate)
                    && (candidate instanceof Player || candidate == getLastHurtByMob());
        }
        @Override public BossCpuResourceSystem resources() { return cpuResources; }
        @Override public boolean incomingThreat(LivingEntity target) { return hasIncomingProjectile(target); }
        @Override public boolean recentHitReaction() { return tickCount - hurtMark <= 4; }

        private void tick() {
            wander.anchorIfAbsent(position());
            cpu.tick(this);
        }

        @Override public boolean actionLocked() {
            return isAttack(action) || isBoost(action) || action == Action.BOOST_END || action == Action.RECOVER;
        }

        @Override public Set<BossCpuAction> availableActions(BossCpuSituation situation, int phase) {
            prediction = situation.prediction();
            tickPassiveState(situation.target());
            EnumSet<BossCpuAction> available = EnumSet.noneOf(BossCpuAction.class);
            int band = rangeBand(situation.distance());
            if (band != rangeBand) { rangeBand = band; volleysAtRange = 0; }
            if (cpuResources.recoveryRequired() && onGround()) available.add(BossCpuAction.RECOVER);
            if (cpuResources.ready(BossCpuResourceSystem.Cooldown.ATTACK)
                    && situation.distance() <= MELEE_RANGE) available.add(BossCpuAction.MELEE);
            if (cpuResources.ready(BossCpuResourceSystem.Cooldown.ATTACK) && !isMobileBeamActive()
                    && ((band == 2 && volleysAtRange < FAR_VOLLEYS_BEFORE_APPROACH)
                    || (band == 1 && volleysAtRange < 1))) available.add(BossCpuAction.RANGED);

            double gauge = cpuResources.fraction();
            double engageRange = BOOST_ENGAGE_RANGE + (gauge > .8D ? 4.0D : 0.0D);
            cautious = gauge < .4D && !enraged;
            if (cpuResources.current() >= boostCost(BOOST_DURATION_TICKS)
                    && cpuResources.ready(BossCpuResourceSystem.Cooldown.ATTACK) && !isMobileBeamActive()
                    && ((situation.targetRecovering() && situation.distance() <= engageRange + 5.0D
                    && situation.distance() > MELEE_RANGE + 1.0D)
                    || (!cautious && (situation.distance() <= engageRange || volleysAtRange > 0)
                    && situation.distance() > MELEE_RANGE + 1.0D))) available.add(BossCpuAction.BOOST);
            if (cpuResources.ready(BossCpuResourceSystem.Cooldown.BACKSTEP)
                    && situation.distance() <= BACKSTEP_TRIGGER_RANGE
                    && cpuResources.current() >= BACKSTEP_DURATION_TICKS * BOOST_COST_PER_TICK) {
                available.add(BossCpuAction.BACKSTEP);
            }
            if (cpuResources.ready(BossCpuResourceSystem.Cooldown.EVADE)
                    && cpuResources.current() >= dodgeCost()
                    && (situation.distance() <= DODGE_REACTION_RANGE || situation.incomingThreat())) {
                available.add(BossCpuAction.EVADE);
            }
            return available;
        }

        /**
         * Metal General's real numbers. Endlag lives in the ATTACK cooldown and the locked actions, so the
         * arbiter's extra recovery is zeroed; costs are fractions of the boost gauge.
         */
        @Override public BossCpuActionSpec spec(BossCpuAction selected) {
            BossCpuActionSpec base = BossCpuActionSpec.defaultFor(selected, CPU_PROFILE);
            double capacity = BOOST_CAPACITY;
            return switch (selected) {
                case MELEE -> base.withRecovery(0);
                case RANGED -> base.withRecovery(0).withCooldown(BossCpuResourceSystem.Cooldown.ATTACK);
                case BOOST -> base.withRange(MELEE_RANGE + 1.0D, BOOST_ENGAGE_RANGE + 9.0D)
                        .withCost(boostCost(BOOST_DURATION_TICKS) / capacity)
                        .withCooldown(BossCpuResourceSystem.Cooldown.ATTACK);
                case EVADE -> base.withRecovery(0).withCost(dodgeCost() / capacity);
                case BACKSTEP -> base.withRecovery(0).withRange(0.0D, BACKSTEP_TRIGGER_RANGE * 1.5D)
                        .withCost(BACKSTEP_DURATION_TICKS * BOOST_COST_PER_TICK / capacity);
                default -> base;
            };
        }

        @Override public Set<BossCpuMovementSystem.Locomotion> locomotionCapabilities() {
            return EnumSet.of(BossCpuMovementSystem.Locomotion.WALK,
                    BossCpuMovementSystem.Locomotion.BOOST, BossCpuMovementSystem.Locomotion.JUMP);
        }

        @Override public void tickLockedAction(BossCpuSituation situation, int phase) {
            prediction = situation.prediction();
            tickPassiveState(situation.target());
            if (isRangedAttack(action) && actionTick >= MetalGeneralBeam.START_TICK + 5
                    && situation.attackTelegraph() && cpuResources.ready(BossCpuResourceSystem.Cooldown.EVADE)
                    && cpuResources.current() >= dodgeCost()
                    && random.nextFloat() < (enraged ? .50F : .25F)) {
                cpuResources.setCooldown(BossCpuResourceSystem.Cooldown.ATTACK, ATTACK_COOLDOWN_TICKS);
                execute(BossCpuAction.EVADE, situation, phase);
                return;
            }
            advanceAction(situation.target());
        }

        @Override public void execute(BossCpuAction selected, BossCpuSituation situation, int phase) {
            LivingEntity target = situation.target();
            switch (selected) {
                case EVADE -> beginDodge();
                case BACKSTEP -> beginBackstep(target);
                case MELEE -> {
                    stopMobileWeapons();
                    beginAttack(switch (meleeComboStep) {
                        case 2 -> Action.SLASH_2;
                        case 3 -> Action.SLASH_3;
                        default -> Action.SLASH_1;
                    });
                    meleeComboStep = meleeComboStep % 3 + 1;
                }
                case RANGED -> {
                    int band = rangeBand(situation.distance());
                    Action shot = band == 2 ? Action.BACKPACK_FIRE
                            : enraged && random.nextFloat() < .20F ? Action.FULL_BURST
                            : random.nextFloat() < .30F ? Action.WAIST_PAIR
                            : (nextWaistLeft ? Action.WAIST_LEFT : Action.WAIST_RIGHT);
                    if (shot == Action.WAIST_LEFT || shot == Action.WAIST_RIGHT) nextWaistLeft = !nextWaistLeft;
                    beginAttack(shot);
                    volleysAtRange++;
                }
                case BOOST -> {
                    if (beginEngageBoost(target)) volleysAtRange = 0;
                }
                case RECOVER -> {
                    cpuResources.beginRecovery();
                    setAction(Action.RECOVER);
                    stopMoving();
                }
                default -> { }
            }
        }

        @Override public void move(BossCpuMovementSystem.Command command,
                                   BossCpuSituation situation, int phase) {
            if (command.locomotion() == BossCpuMovementSystem.Locomotion.BOOST) {
                if (beginEngageBoost(situation.target())) return;
                command = new BossCpuMovementSystem.Command(command.intent(),
                        BossCpuMovementSystem.Locomotion.WALK);
            }
            cautious = cpuResources.fraction() < .4D && !enraged;
            movement.execute(MetalGeneralEntity.this, situation.target(), situation, CPU_PROFILE,
                    command, CPU_APPROACH_SPEED, ORBIT_SPEED, CPU_MOVEMENT_RESPONSE,
                    CPU_OBSTACLE_JUMP, CPU_OBSTACLE_BYPASS_TICKS, locomotionCapabilities(), random,
                    CPU_MOVE_STYLE);
        }

        @Override public void onNoTarget() {
            stopMobileWeapons();
            if (isAttack(action) || isBoost(action) || action == Action.BOOST_END) setAction(Action.IDLE);
            if (cpuResources.recoveryRequired()) {
                cpuResources.restore(2);
                if (cpuResources.current() >= cpuResources.capacity()) cpuResources.refill();
            } else {
                cpuResources.regenerate(1);
            }
            if (action == Action.RECOVER) {
                advanceAction(null);
            } else {
                wander.tick(MetalGeneralEntity.this, WANDER);
            }
            rangeBand = -1;
            volleysAtRange = 0;
        }

        @Override public void onTargetChanged(LivingEntity previous, LivingEntity next) {
            if (next != null) wander.interrupt();
            rangeBand = -1;
            volleysAtRange = 0;
        }

        @Override public void onPhaseChanged(int previousPhase, int nextPhase) {
            phase = nextPhase;
            boolean phaseEnraged = nextPhase >= 2;
            if (phaseEnraged && !enraged) {
                playSound(SoundEvents.ENDER_DRAGON_GROWL, 1.3F, 1.2F);
                cpuResources.refill();
            }
            enraged = phaseEnraged;
        }

        private void tickPassiveState(LivingEntity target) {
            updateMobileWeapons(target);
            if (!isBoost(action)) cpuResources.regenerate(1);
            if (cpuResources.current() <= 0 && onGround() && !cpuResources.recoveryRequired()) {
                cpuResources.beginRecovery();
            }
        }

        private int rangeBand(double distance) {
            return distance > FAR_WEAPON_RANGE ? 2 : distance > BOOST_ENGAGE_RANGE ? 1 : 0;
        }

        private boolean isRangedAttack(Action current) {
            return current == Action.BACKPACK_FIRE || current == Action.WAIST_LEFT
                    || current == Action.WAIST_RIGHT || current == Action.WAIST_PAIR
                    || current == Action.FULL_BURST;
        }
        private boolean hasIncomingProjectile(LivingEntity target) {
            Vec3 center = getBoundingBox().getCenter();
            AABB scan = getBoundingBox().inflate(18.0D);
            for (Projectile projectile : level().getEntitiesOfClass(Projectile.class, scan,
                    shot -> shot.isAlive() && shot.getOwner() == target)) {
                Vec3 velocity = projectile.getDeltaMovement();
                double speedSqr = velocity.lengthSqr();
                if (speedSqr < 1.0E-4D) continue;
                Vec3 toBoss = center.subtract(projectile.position());
                double ticksToClosest = toBoss.dot(velocity) / speedSqr;
                if (ticksToClosest < 0.0D || ticksToClosest > 24.0D) continue;
                Vec3 closest = projectile.position().add(velocity.scale(ticksToClosest));
                double hitRadius = 0.8D + getBbWidth() * 0.5D + projectile.getBbWidth() * 0.5D;
                if (closest.distanceToSqr(center) <= hitRadius * hitRadius) return true;
            }
            return false;
        }

        private void updateMobileWeapons(LivingEntity target) {
            if (isBoost(action) || action == Action.BOOST_END
                    || getDeltaMovement().horizontalDistanceSqr() > .01D) {
                stopMobileWeapons();
                return;
            }

            int leftTick = entityData.get(MOBILE_LEFT_TICK);
            int rightTick = entityData.get(MOBILE_RIGHT_TICK);
            if (leftTick >= 0) {
                leftTick++;
                entityData.set(MOBILE_LEFT_TICK, leftTick >= 15 ? -1 : leftTick);
            }
            if (rightTick >= 0) {
                rightTick++;
                entityData.set(MOBILE_RIGHT_TICK, rightTick >= 15 ? -1 : rightTick);
            }
            if (leftTick >= 0 || rightTick >= 0) trackBeam(target);
            if (isMobileFiringTick(leftTick) && (leftTick - MetalGeneralBeam.MOBILE_START_TICK) % 3 == 0) {
                damageMobileBeam(leftTick, true);
            } else if (isMobileFiringTick(rightTick)
                    && (rightTick - MetalGeneralBeam.MOBILE_START_TICK) % 3 == 0) {
                damageMobileBeam(rightTick, false);
            }
        }

        private void stopMobileWeapons() {
            entityData.set(MOBILE_LEFT_TICK, -1);
            entityData.set(MOBILE_RIGHT_TICK, -1);
        }

        private void damageMobileBeam(int tick, boolean left) {
            Vec3 direction = getBeamDirection();
            if (direction.lengthSqr() < 1.0E-8D) return;
            double damage = getAttributeValue(Attributes.ATTACK_DAMAGE) * (enraged ? 1.2D : 1.0D);
            java.util.Set<LivingEntity> hitThisPulse = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            String emitter = left ? "beam3" : "beam4";
            String animation = left ? "beam1" : "beam2";
            Vec3 origin = MetalGeneralBeam.mobileOrigin(MetalGeneralEntity.this, emitter, tick, animation);
            Vec3 end = level().clip(new net.minecraft.world.level.ClipContext(origin, origin.add(direction.scale(MetalGeneralBeam.RANGE)),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, MetalGeneralEntity.this)).getLocation();
            Vec3 segment = end.subtract(origin);
            if (segment.lengthSqr() < 1.0E-6D) return;
            for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class,
                    new AABB(origin, end).inflate(MetalGeneralBeam.RADIUS + 1.0D), e -> e != MetalGeneralEntity.this && e.isAlive())) {
                if (hitThisPulse.contains(victim)) continue;
                double t = Mth.clamp(victim.getBoundingBox().getCenter().subtract(origin).dot(segment) / segment.lengthSqr(), 0.0D, 1.0D);
                Vec3 closest = origin.add(segment.scale(t));
                if (victim.getBoundingBox().inflate(MetalGeneralBeam.RADIUS).contains(closest)
                        && victim.hurt(damageSources().mobAttack(MetalGeneralEntity.this), (float)damage)) hitThisPulse.add(victim);
            }
        }

        private boolean beginEngageBoost(LivingEntity target) {
            int duration = BOOST_DURATION_TICKS;
            int cost = boostCost(duration);
            if (cpuResources.current() < cost) return false;

            double distance = distanceTo(target);
            bdArcSide = random.nextBoolean() ? 1 : -1;
            double arc = Math.toRadians(BD_ARC_ANGLE_DEG) * bdArcSide
                    * Mth.clamp((distance - MELEE_RANGE) / BD_ARC_RANGE, 0.0D, 1.0D);
            Vec3 toward = target.position().subtract(position()).multiply(1, 0, 1).normalize()
                    .yRot((float) arc);

            double speed = BD_TOP_SPEED * Mth.clamp(distance / PREFERRED_RANGE, 0.6D, 1.0D);
            beginBoost(Action.BOOST_FORWARD, toward, duration, speed);
            return true;
        }

        private boolean switchToFlankingPlayer(LivingEntity current) {
            if (!(current instanceof Player)) return false;
            Vec3 currentDirection = current.position().subtract(position()).multiply(1, 0, 1).normalize();
            AABB area = getBoundingBox().inflate(32.0D);
            List<Player> players = level().getEntitiesOfClass(Player.class, area,
                    p -> p.isAlive() && !p.isCreative() && !p.isSpectator() && p != current);
            return players.stream().filter(p -> currentDirection.dot(p.position().subtract(position()).multiply(1, 0, 1).normalize()) < .35D)
                    .min(java.util.Comparator.comparingDouble(MetalGeneralEntity.this::distanceTo))
                    .map(p -> { setTarget(p); return true; }).orElse(false);
        }

        private void beginDodge() {
            LivingEntity lockOn = getTarget();
            if (lockOn != null) faceTarget(lockOn, 180.0F);
            dodgeFacing = getYRot();
            Action dodge = random.nextBoolean() ? Action.DODGE_LEFT : Action.DODGE_RIGHT;
            Vec3 forward = getLookAngle().multiply(1, 0, 1).normalize();
            Vec3 side = new Vec3(-forward.z, 0, forward.x).normalize();
            if (dodge == Action.DODGE_RIGHT) side = side.scale(-1);
            int duration = DODGE_DURATION_TICKS;
            double speed = impulsePeak(STEP_DISTANCE, duration - STEP_STARTUP_TICKS);
            beginBoost(dodge, side, duration, speed);
            cpuResources.setCooldown(BossCpuResourceSystem.Cooldown.EVADE, DODGE_COOLDOWN_TICKS);
            hurtMark = Integer.MIN_VALUE / 2;
            playSound(SoundEvents.PLAYER_ATTACK_SWEEP, .8F, 1.35F);
        }

        private void beginBackstep(LivingEntity target) {
            Vec3 away = position().subtract(target.position()).multiply(1, 0, 1).normalize();
            int duration = BACKSTEP_DURATION_TICKS;
            double speed = impulsePeak(BACKSTEP_DISTANCE, duration - STEP_STARTUP_TICKS);
            beginBoost(Action.BOOST_BACK, away, duration, speed);
            cpuResources.setCooldown(BossCpuResourceSystem.Cooldown.BACKSTEP, BACKSTEP_COOLDOWN_TICKS);
        }

        private void faceDirection(Vec3 direction, float maxTurn) {
            if (direction.horizontalDistanceSqr() < 1.0E-5D) return;
            float desired = (float)(Mth.atan2(direction.z, direction.x) * (180.0D / Math.PI)) - 90.0F;
            float yaw = Mth.approachDegrees(getYRot(), desired, maxTurn);
            setYRot(yaw); setYBodyRot(yaw); setYHeadRot(yaw);
        }

        private void faceTarget(LivingEntity target, float maxTurn) {
            faceDirection(target.getEyePosition().subtract(getEyePosition()), maxTurn);
        }

        private double impulsePeak(double distance, int ticks) {
            int n = Math.max(1, ticks);
            return distance * (1.0D - STEP_DECAY) / (1.0D - Math.pow(STEP_DECAY, n));
        }

        private int boostCost(int duration) {
            return duration * BOOST_COST_PER_TICK / (enraged ? 2 : 1);
        }

        private int dodgeCost() { return boostCost(DODGE_DURATION_TICKS); }

        private void beginBoost(Action next, Vec3 direction, int duration, double speed) {
            setAction(next); actionDuration = duration;
            cpuResources.spend(boostCost(duration));
            boostDir = direction.normalize();
            boostPeak = speed * (enraged ? 1.15D : 1.0D);
            boostSpeedCurrent = 0.0D;
            setDeltaMovement(0.0D, getDeltaMovement().y, 0.0D);
        }
        private void beginAttack(Action selected) {
            setAction(selected); actionTick = 0; hitThisSwing = false; swingConnected = false; beamHitTarget = false;
            entityData.set(ACTION_TICK, 0);
            LivingEntity target = getTarget();
            if (target != null) {
                Vec3 aim = aimPoint(target).subtract(getEyePosition()).normalize();
                entityData.set(BEAM_DIRECTION, new Vector3f((float)aim.x, (float)aim.y, (float)aim.z));
            }
            setDeltaMovement(0.0D, getDeltaMovement().y, 0.0D);
        }

        private void advanceAction(LivingEntity target) {
            actionTick++;
            entityData.set(ACTION_TICK, actionTick);
            if (isBoost(action)) {
                if (action == Action.DODGE_LEFT || action == Action.DODGE_RIGHT) {
                    setYRot(dodgeFacing); setYBodyRot(dodgeFacing); setYHeadRot(dodgeFacing);
                } else if (action == Action.BOOST_BACK) {
                    faceTarget(target, 12.0F);
                } else {
                    faceDirection(boostDir, 18.0F);
                }
                int startup = action == Action.BOOST_FORWARD ? BOOST_STARTUP_TICKS : STEP_STARTUP_TICKS;
                if (actionTick <= startup) {
                    setDeltaMovement(0.0D, getDeltaMovement().y, 0.0D);
                    return;
                }
                if (action == Action.BOOST_FORWARD) {

                    if (action == Action.BOOST_FORWARD && target != null) {
                        Vec3 want = target.position().subtract(position()).multiply(1.0D, 0.0D, 1.0D);
                        if (want.lengthSqr() > 1.0E-6D) {
                            double arc = Math.toRadians(BD_ARC_ANGLE_DEG) * bdArcSide
                                    * Mth.clamp((distanceTo(target) - MELEE_RANGE) / BD_ARC_RANGE, 0.0D, 1.0D);
                            Vec3 steered = boostDir.scale(1.0D - BD_HOMING)
                                    .add(want.normalize().yRot((float) arc).scale(BD_HOMING));
                            if (steered.lengthSqr() > 1.0E-6D) boostDir = steered.normalize();
                        }
                    }
                    boostSpeedCurrent = boostPeak;
                } else {

                    boostSpeedCurrent = actionTick == startup + 1 ? boostPeak : boostSpeedCurrent * STEP_DECAY;
                }
                Vec3 motion = boostDir.scale(boostSpeedCurrent);
                setDeltaMovement(motion.x, getDeltaMovement().y, motion.z);
                boolean reachedEngagementRange = action == Action.BOOST_FORWARD && target != null
                        && actionTick >= 5
                        && distanceTo(target) <= MELEE_RANGE + 1.0D;
                if (actionTick >= actionDuration || reachedEngagementRange) {
                    boostEndInitialSpeed = boostSpeedCurrent;
                    setAction(Action.BOOST_END);
                }
                return;
            }
            if (action == Action.BOOST_END) {

                double remaining = Math.max(0.0D, 1.0D - actionTick / (double) BOOST_END_TICKS);
                boostSpeedCurrent = boostEndInitialSpeed * remaining;
                if (boostSpeedCurrent > 0.0D) {
                    Vec3 slide = boostDir.scale(boostSpeedCurrent);
                    setDeltaMovement(slide.x, getDeltaMovement().y, slide.z);
                } else {
                    setDeltaMovement(0.0D, getDeltaMovement().y, 0.0D);
                }
                if (actionTick >= BOOST_END_TICKS) setAction(Action.IDLE);
                return;
            }
            if (action == Action.RECOVER) {
                stopMoving();
                if (actionTick >= BOOST_RECOVERY_TICKS) {
                    cpuResources.refill();
                    setAction(Action.IDLE);
                }
                return;
            }
            if (action == Action.SLASH_1 || action == Action.SLASH_2 || action == Action.SLASH_3) {
                faceTarget(target, 18.0F);
                int hitTick = action == Action.SLASH_3 ? 40 : 25;
                int duration = action == Action.SLASH_3 ? 60 : 45;
                if (!hitThisSwing && actionTick >= hitTick) { swingConnected = performSwordHit(target); hitThisSwing = true; }
                if (action == Action.SLASH_3 && actionTick == 20 && onGround()) setDeltaMovement(getDeltaMovement().x, .62D, getDeltaMovement().z);
                if (actionTick >= duration) finishAttack();
                return;
            }
            if (action == Action.BACKPACK_FIRE || action == Action.WAIST_LEFT || action == Action.WAIST_RIGHT || action == Action.WAIST_PAIR || action == Action.FULL_BURST) {
                faceTarget(target, 12.0F);
                trackBeam(target);
                if (MetalGeneralBeam.isFiring(action, actionTick) && (actionTick - MetalGeneralBeam.START_TICK) % MetalGeneralBeam.DAMAGE_INTERVAL == 0) {
                    damageAlongBeam();
                }
                if (actionTick == MetalGeneralBeam.START_TICK) playSound(SoundEvents.BEACON_POWER_SELECT, 1.4F, 1.8F);
                int duration = action == Action.WAIST_LEFT || action == Action.WAIST_RIGHT || action == Action.WAIST_PAIR ? 45 : 45;
                if (actionTick >= duration) finishAttack();
            }
        }

        /** Lead the beam using the CPU's position-history prediction (scaled by difficulty and target agility). */
        private Vec3 aimPoint(LivingEntity target) {
            if (!prediction.isValid() || prediction.position().distanceToSqr(target.position()) > 4.0D) {
                return target.getEyePosition();
            }
            return prediction.leadPosition(6.0D).add(0.0D, target.getEyeHeight(), 0.0D);
        }

        private void trackBeam(LivingEntity target) {
            Vec3 desired = aimPoint(target).subtract(getEyePosition()).normalize();
            Vec3 current = getBeamDirection();
            Vec3 next = current.scale(.88D).add(desired.scale(.12D)).normalize();
            entityData.set(BEAM_DIRECTION, new Vector3f((float)next.x, (float)next.y, (float)next.z));
        }

        private boolean performSwordHit(LivingEntity target) {
            boolean anyHit = false;
            boolean slam = action == Action.SLASH_3;
            Vec3 center = position().add(0.0D, slam ? 0.5D : getBbHeight() * .45D, 0.0D);
            Vec3 forward = getLookAngle().multiply(1.0D, 0.0D, 1.0D).normalize();
            AABB area = new AABB(position().x - MELEE_RANGE, position().y - 4.0D, position().z - MELEE_RANGE,
                    position().x + MELEE_RANGE, position().y + getBbHeight() + 4.0D, position().z + MELEE_RANGE);
            List<LivingEntity> victims = level().getEntitiesOfClass(LivingEntity.class, area,
                    entity -> entity != MetalGeneralEntity.this && entity.isAlive());
            for (LivingEntity victim : victims) {
                Vec3 offset = victim.getBoundingBox().getCenter().subtract(center);
                Vec3 horizontal = offset.multiply(1.0D, 0.0D, 1.0D);
                if (horizontal.lengthSqr() > MELEE_RANGE * MELEE_RANGE || Math.abs(offset.y) > 4.0D) continue;
                if (!slam && horizontal.lengthSqr() > 1.0E-5D
                        && horizontal.normalize().dot(forward) < 0.0D) continue;
                if (!victim.hurt(damageSources().mobAttack(MetalGeneralEntity.this), (float)getAttributeValue(Attributes.ATTACK_DAMAGE))) continue;
                anyHit = true;
                Vec3 knockback = slam ? horizontal.normalize() : forward;
                if (knockback.lengthSqr() < 1.0E-5D) knockback = forward;
                victim.knockback(slam ? 1.15D : .9D, -knockback.x, -knockback.z);
            }
            playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6F, slam ? .55F : .65F + random.nextFloat() * .2F);
            return anyHit;
        }

        private void damageAlongBeam() {
            Vec3 direction = getBeamDirection();
            if (direction.lengthSqr() < 1.0E-8D) return;
            double damage = getAttributeValue(Attributes.ATTACK_DAMAGE) * (enraged ? 1.2D : 1.0D);
            java.util.Set<LivingEntity> hitThisPulse = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            for (String emitter : MetalGeneralBeam.emitters(action)) {
                Vec3 origin = MetalGeneralBeam.origin(MetalGeneralEntity.this, emitter, actionTick);
                Vec3 end = level().clip(new net.minecraft.world.level.ClipContext(origin, origin.add(direction.scale(MetalGeneralBeam.RANGE)),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, MetalGeneralEntity.this)).getLocation();
                Vec3 segment = end.subtract(origin);
                if (segment.lengthSqr() < 1.0E-6D) continue;
                for (LivingEntity victim : level().getEntitiesOfClass(LivingEntity.class, new AABB(origin, end).inflate(MetalGeneralBeam.RADIUS + 1.0D), e -> e != MetalGeneralEntity.this && e.isAlive())) {
                    if (hitThisPulse.contains(victim)) continue;
                    double t = Math.max(0.0D, Math.min(1.0D, victim.getBoundingBox().getCenter().subtract(origin).dot(segment) / segment.lengthSqr()));
                    Vec3 closest = origin.add(segment.scale(t));
                    if (victim.getBoundingBox().inflate(MetalGeneralBeam.RADIUS).contains(closest)
                            && victim.hurt(damageSources().mobAttack(MetalGeneralEntity.this), (float)damage)) {
                        hitThisPulse.add(victim);
                        if (victim == getTarget()) beamHitTarget = true;
                    }
                }
            }
        }

        private void finishAttack() {
            boolean slash = action == Action.SLASH_1 || action == Action.SLASH_2 || action == Action.SLASH_3;
            cpu.reportAttackResult(slash ? BossCpuAction.MELEE : BossCpuAction.RANGED,
                    slash ? swingConnected : beamHitTarget);
            double scale = enraged ? .65D : 1.0D;
            if (slash && swingConnected && action != Action.SLASH_3) {
                cpuResources.setCooldown(BossCpuResourceSystem.Cooldown.ATTACK, 2);
            } else if (slash) {
                cpuResources.setCooldown(BossCpuResourceSystem.Cooldown.ATTACK,
                        (int)(ATTACK_COOLDOWN_TICKS * 2 * scale));
                meleeComboStep = 1;
            } else {
                cpuResources.setCooldown(BossCpuResourceSystem.Cooldown.ATTACK,
                        (int)(ATTACK_COOLDOWN_TICKS * scale));
            }
            setAction(Action.IDLE);
        }

        private void stopMoving() { movement.stop(MetalGeneralEntity.this, .3D); }
    }
}
