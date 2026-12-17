package com.niko.ragnarok.entity.geckolib_entity.Costom.Boss;

import com.niko.ragnarok.entity.Boss_Monster;
import com.niko.ragnarok.entity.others.MetalGeneralBeam;
import com.niko.ragnarok.entity.others.HumanoidMachineCombatBrain;
import com.niko.ragnarok.entity.others.HumanoidMachineNavigation;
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
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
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
    private static final double MELEE_RANGE = 10.0D;
    private static final double BOOST_ENGAGE_RANGE = 14.0D;
    private static final double FAR_WEAPON_RANGE = 22.0D;
    // ---- ブースト挙動(速度の単位は ブロック/tick) ----
    // ステップ/バックステップ: ACのクイックブースト風。初速が最大で、指数減衰しながら滑る
    private static final double STEP_DISTANCE = 10.0D;      // ステップ1回の総移動距離
    private static final double BACKSTEP_DISTANCE = 8.0D;   // バックステップの総移動距離
    private static final double STEP_DECAY = 0.87D;         // 毎tickの速度保持率(小さいほど鋭く止まる)
    private static final int STEP_STARTUP_TICKS = 2;        // ステップの予備動作(0で完全即発進)
    // ブーストダッシュ: 2tickの溜めのあと一気に巡航速度へ到達する
    private static final double BD_TOP_SPEED = 0.85D;
    private static final double BD_HOMING = 0.08D;          // 毎tickの誘導強度(0で直進)
    // 終了後の慣性スライド(BOOST_END中に毎tick掛かる)
    private static final double BOOST_SLIDE_DECAY = 0.78D;
    // BDの回り込み軌道(遠いほど大きく弧を描き、近づくと真っ直ぐ寄る)
    private static final double BD_ARC_ANGLE_DEG = 35.0D;
    private static final double BD_ARC_RANGE = 14.0D;
    private static final double ORBIT_SPEED = 0.10D;
    private static final double NAVIGATION_APPROACH_SPEED = 0.28D;
    private static final double NAVIGATION_ACCELERATION = 0.22D;
    private static final double NAVIGATION_OBSTACLE_JUMP = 0.42D;
    private static final int NAVIGATION_OBSTACLE_BYPASS_TICKS = 18;
    private static final double MOBILE_FIRE_RANGE = 30.0D;
    private static final double BACKSTEP_TRIGGER_RANGE = 3.5D;
    private static final double BACKSTEP_CHANCE = .35D;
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
    private static final int MOBILE_FIRE_COOLDOWN_TICKS = 35;
    private static final HumanoidMachineCombatBrain.Profile CPU_PROFILE = new HumanoidMachineCombatBrain.Profile(
            MELEE_RANGE, PREFERRED_RANGE, 0.40D, 6, PLAYER_RECOVERY_TICKS, 8,
            0.90D, 0.85D, 0.78D, 0.55D, 0.75D, 0.18D, 0.60D);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private Action action = Action.IDLE;
    private int actionTick, boost, hurtMark;
    private int previousAnimationAction = -1;
    private int previousLeftShotTick = -1, previousRightShotTick = -1;
    private boolean needsBoostRecovery;

    public MetalGeneralEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.xpReward = 50;
        this.boost = BOOST_CAPACITY;
        this.hurtMark = Integer.MIN_VALUE / 2;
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
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MetalGeneralAttackGoal());
        goalSelector.addGoal(2, new WaterAvoidingRandomStrollGoal(this, 0.8D));
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 12.0F));
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override public boolean canUse() {
                return isCombatTarget(MetalGeneralEntity.this.getLastHurtByMob()) && super.canUse();
            }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                candidate -> !(candidate instanceof Player player) || (!player.isCreative() && !player.isSpectator())));
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof LivingEntity attacker
                && isCombatTarget(attacker)) {
            setTarget(attacker);
            hurtMark = tickCount;
        }
        return hurt;
    }

    private static boolean isCombatTarget(LivingEntity candidate) {
        return candidate != null && candidate.isAlive()
                && (!(candidate instanceof Player player) || (!player.isCreative() && !player.isSpectator()));
    }

    private static boolean isAttack(Action a) { return a.ordinal() >= Action.SLASH_1.ordinal() && a.ordinal() <= Action.FULL_BURST.ordinal(); }
    private static boolean isRangedAttack(Action a) {
        return a == Action.BACKPACK_FIRE || a == Action.WAIST_LEFT || a == Action.WAIST_RIGHT
                || a == Action.WAIST_PAIR || a == Action.FULL_BURST;
    }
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
            controller.transitionLength(isRangedAttack(current) ? 0 : 4);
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
            controller.setAnimationSpeed(1.0D);
            RawAnimation combatAnimation = isBoost(current)
                    ? RawAnimation.begin().thenLoop(current.animation)
                    : RawAnimation.begin().thenPlay(current.animation);
            return state.setAndContinue(combatAnimation);
        }));
        controllers.add(new AnimationController<>(this, "mobile_left_weapon", 0, state -> {
            int tick = getMobileLeftTick();
            if (tick < 0) { previousLeftShotTick = -1; return PlayState.STOP; }
            if (previousLeftShotTick < 0) state.getController().forceAnimationReset();
            previousLeftShotTick = tick;
            return state.setAndContinue(RawAnimation.begin().thenPlay("beam1"));
        }));
        controllers.add(new AnimationController<>(this, "mobile_right_weapon", 0, state -> {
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
        tag.putInt("MetalBoost", boost);
        tag.putBoolean("MetalNeedsBoostRecovery", needsBoostRecovery);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        boost = tag.contains("MetalBoost") ? tag.getInt("MetalBoost") : BOOST_CAPACITY;
        needsBoostRecovery = tag.getBoolean("MetalNeedsBoostRecovery") || boost <= 0;
    }

    public enum Action {
        IDLE(null), DODGE_LEFT("boost_left"), DODGE_RIGHT("boost_right"), BOOST_FORWARD("boost_forward"), BOOST_BACK("boost_back"), BOOST_END("boost_end"),
        SLASH_1("sword_slash_1"), SLASH_2("sword_slash_2"), SLASH_3("sword_slash_3"), BACKPACK_FIRE("backpack_fire"), WAIST_LEFT("waist_left_fire"), WAIST_RIGHT("waist_right_fire"), WAIST_PAIR("waist_pair_fire"), FULL_BURST("full_burst"), RECOVER(null), DEATH("death");
        final String animation; Action(String animation) { this.animation = animation; }
    }

    private enum MovementIntent { NONE, APPROACH, ORBIT }

    /** Gradius-style single owner for Metal General's movement and combat state machine. */
    private final class MetalGeneralAttackGoal extends Goal {
        private int actionDuration;
        private int attackCooldown;
        private int dodgeCooldown;
        private int backstepCooldown;
        private int mobileFireCooldown;
        private int targetSwitchCooldown;
        private int meleeComboStep = 1;
        private int rangeBand = -1;
        private int volleysAtRange;
        private boolean hitThisSwing;
        private boolean enraged;
        private boolean nextWaistLeft = true;
        private boolean nextMobileShotLeft = true;
        private boolean swingConnected;
        private boolean cautious;
        private int bdArcSide = 1;
        private float dodgeFacing;
        private Vec3 boostDir = Vec3.ZERO;
        private double boostPeak;
        private double boostSpeedCurrent;
        private MovementIntent movementIntent = MovementIntent.NONE;
        private final HumanoidMachineNavigation combatNavigation = new HumanoidMachineNavigation();
        private final HumanoidMachineCombatBrain cpuBrain = new HumanoidMachineCombatBrain();
        private HumanoidMachineCombatBrain.OpponentRead opponentRead =
                new HumanoidMachineCombatBrain.OpponentRead(false, false, false, false, 0);

        private MetalGeneralAttackGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        private void tickCombatGoal() {
            if (isDeadOrDying()) { stopMobileWeapons(); setAction(Action.DEATH); return; }
            LivingEntity target = getTarget();
            if (!isCombatTarget(target) || distanceToSqr(target) > 64 * 64) {
                if (target != null) setTarget(null);
                resetCombatForNoTarget();
                return;
            }
            if (attackCooldown > 0) attackCooldown--;
            if (dodgeCooldown > 0) dodgeCooldown--;
            if (backstepCooldown > 0) backstepCooldown--;
            if (targetSwitchCooldown > 0) targetSwitchCooldown--;
            updateMobileWeapons(target);
            if (!needsBoostRecovery && boost < BOOST_CAPACITY
                    && action != Action.DODGE_LEFT && action != Action.DODGE_RIGHT && action != Action.BOOST_FORWARD && action != Action.BOOST_BACK) boost++;
            boolean nowEnraged = getHealth() <= getMaxHealth() * .35F;
            if (nowEnraged && !enraged) {
                playSound(SoundEvents.ENDER_DRAGON_GROWL, 1.3F, 1.2F);
                boost = BOOST_CAPACITY;          // 覚醒: ゲージ全回復
                needsBoostRecovery = false;
            }
            enraged = nowEnraged;

            if (targetSwitchCooldown == 0 && switchToFlankingPlayer(target)) {
                target = getTarget();
                targetSwitchCooldown = 100;
                cpuBrain.resetTargetRead();
            }

            opponentRead = cpuBrain.observe(
                    target.getAttackAnim(0.0F) > 0.20F, target.onGround(), CPU_PROFILE);

            if (isAttack(action)) {
                movementIntent = MovementIntent.NONE;
                advanceAction(target);
                return;
            }
            if (isBoost(action) || action == Action.BOOST_END || action == Action.RECOVER) return;

            double distance = distanceTo(target);
            double gauge = boost / (double) BOOST_CAPACITY;
            double engageRange = BOOST_ENGAGE_RANGE + (gauge > .8D ? 4.0D : 0.0D); // ゲージ満タンなら強気に突っ込む
            cautious = gauge < .4D && !enraged;                                    // ゲージ少なめなら着地して様子見
            if (boost <= 0 && onGround()) {
                needsBoostRecovery = true;
                setAction(Action.RECOVER);
                stopMoving();
                movementIntent = MovementIntent.NONE;
                return;
            }

            double meleeReach = MELEE_RANGE;
            int backstepCost = BACKSTEP_DURATION_TICKS
                    * BOOST_COST_PER_TICK;
            int band = distance > FAR_WEAPON_RANGE ? 2 : distance > BOOST_ENGAGE_RANGE ? 1 : 0;
            if (band != rangeBand) { rangeBand = band; volleysAtRange = 0; }
            boolean canRanged = attackCooldown == 0 && !isMobileBeamActive()
                    && ((band == 2 && volleysAtRange < FAR_VOLLEYS_BEFORE_APPROACH)
                    || (band == 1 && volleysAtRange < 1));
            boolean canBoost = attackCooldown == 0 && !isMobileBeamActive() && boost >= boostCost(BOOST_DURATION_TICKS)
                    && ((opponentRead.recovering() && distance <= engageRange + 5.0D && distance > meleeReach + 1.0D)
                    || (!cautious && (distance <= engageRange || volleysAtRange > 0) && distance > meleeReach + 1.0D));
            boolean canBackstep = attackCooldown > 2 && !opponentRead.recovering() && backstepCooldown == 0
                    && distance <= BACKSTEP_TRIGGER_RANGE && boost >= backstepCost
                    && random.nextFloat() < BACKSTEP_CHANCE;
            boolean projectileThreat = hasIncomingProjectile(target);
            boolean canDodge = dodgeCooldown == 0 && boost >= dodgeCost()
                    && (distance <= DODGE_REACTION_RANGE || projectileThreat);
            double dodgeChance = projectileThreat ? 0.90D : enraged ? 0.85D : CPU_PROFILE.dodgeChance();
            HumanoidMachineCombatBrain.Intent intent = cpuBrain.choose(
                    new HumanoidMachineCombatBrain.Situation(distance, gauge, false, false,
                            canDodge, canBackstep, attackCooldown == 0 && distance <= meleeReach,
                            canRanged, canBoost,
                            tickCount - hurtMark <= 4, projectileThreat, dodgeChance),
                    opponentRead, CPU_PROFILE, random);

            switch (intent) {
                case EVADE -> {
                    movementIntent = MovementIntent.NONE;
                    beginDodge();
                    return;
                }
                case BACKSTEP -> {
                    movementIntent = MovementIntent.NONE;
                    beginBackstep(target);
                    return;
                }
                case MELEE -> {
                    movementIntent = MovementIntent.NONE;
                    stopMobileWeapons();
                    beginAttack(switch (meleeComboStep) {
                        case 2 -> Action.SLASH_2;
                        case 3 -> Action.SLASH_3;
                        default -> Action.SLASH_1;
                    });
                    meleeComboStep = meleeComboStep % 3 + 1;
                    return;
                }
                case RANGED -> {
                    movementIntent = MovementIntent.NONE;
                    Action shot = band == 2 ? Action.BACKPACK_FIRE
                            : enraged && random.nextFloat() < .20F ? Action.FULL_BURST
                            : random.nextFloat() < .30F ? Action.WAIST_PAIR
                            : (nextWaistLeft ? Action.WAIST_LEFT : Action.WAIST_RIGHT);
                    if (shot == Action.WAIST_LEFT || shot == Action.WAIST_RIGHT) nextWaistLeft = !nextWaistLeft;
                    beginAttack(shot);
                    volleysAtRange++;
                    return;
                }
                case BOOST -> {
                    if (beginEngageBoost(target)) {
                        movementIntent = MovementIntent.NONE;
                        volleysAtRange = 0;
                        return;
                    }
                }
                case RECOVER, CONTINUE_ACTION -> { return; }
                case APPROACH, ORBIT -> {
                    movementIntent = distance > meleeReach ? MovementIntent.APPROACH : MovementIntent.ORBIT;
                }
            }
        }

        private void resetCombatForNoTarget() {
            stopMobileWeapons();
            stopMoving();
            setAction(Action.IDLE);
            movementIntent = MovementIntent.NONE;
            cpuBrain.resetTargetRead();
            rangeBand = -1;
            volleysAtRange = 0;
        }

        private void tickMovementPhase() {
            LivingEntity target = getTarget();
            if (target == null || !target.isAlive()) return;
            if (isBoost(action) || action == Action.BOOST_END || action == Action.RECOVER) {
                advanceAction(target);
            } else if (action == Action.IDLE && movementIntent != MovementIntent.NONE) {
                moveToCombatRange(target, distanceTo(target));
            } else {
                getNavigation().stop();
            }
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
            if (mobileFireCooldown > 0) mobileFireCooldown--;
            double distance = distanceTo(target);
            if (distance <= MELEE_RANGE) {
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

            if (mobileFireCooldown > 0 || isAttack(action) || action == Action.RECOVER || action == Action.DEATH) return;
            boolean moving = isBoost(action) || getNavigation().isInProgress()
                    || getDeltaMovement().horizontalDistanceSqr() > .01D;
            if (!moving || distance > MOBILE_FIRE_RANGE) return;

            entityData.set(MOBILE_LEFT_TICK, nextMobileShotLeft ? 0 : -1);
            entityData.set(MOBILE_RIGHT_TICK, nextMobileShotLeft ? -1 : 0);
            nextMobileShotLeft = !nextMobileShotLeft;
            mobileFireCooldown = MOBILE_FIRE_COOLDOWN_TICKS;
            trackBeam(target);
            playSound(SoundEvents.BEACON_POWER_SELECT, .75F, 2.0F);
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

        private void moveToCombatRange(LivingEntity target, double distance) {
            combatNavigation.tick(MetalGeneralEntity.this, target, distance, PREFERRED_RANGE, MELEE_RANGE,
                    ORBIT_SPEED, NAVIGATION_APPROACH_SPEED, NAVIGATION_ACCELERATION,
                    NAVIGATION_OBSTACLE_BYPASS_TICKS, NAVIGATION_OBSTACLE_JUMP, cautious);
        }

        private boolean beginEngageBoost(LivingEntity target) {
            int duration = BOOST_DURATION_TICKS;
            int cost = boostCost(duration);
            if (boost < cost) return false;

            double distance = distanceTo(target);
            bdArcSide = random.nextBoolean() ? 1 : -1;
            double arc = Math.toRadians(BD_ARC_ANGLE_DEG) * bdArcSide
                    * Mth.clamp((distance - MELEE_RANGE) / BD_ARC_RANGE, 0.0D, 1.0D);
            Vec3 toward = target.position().subtract(position()).multiply(1, 0, 1).normalize()
                    .yRot((float) arc);                                       // 回り込み軌道
            // 近いほど少し控えめな巡航速度にして、突き抜けを防ぐ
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
            cpuBrain.consumeThreatWindow();
            getNavigation().stop();
            LivingEntity lockOn = getTarget();
            if (lockOn != null) faceTarget(lockOn, 180.0F); // ステップは常にロックオン方向を向いてから出す
            dodgeFacing = getYRot();
            Action dodge = random.nextBoolean() ? Action.DODGE_LEFT : Action.DODGE_RIGHT;
            Vec3 forward = getLookAngle().multiply(1, 0, 1).normalize();
            Vec3 side = new Vec3(-forward.z, 0, forward.x).normalize();
            if (dodge == Action.DODGE_RIGHT) side = side.scale(-1);
            int duration = DODGE_DURATION_TICKS;
            double speed = impulsePeak(STEP_DISTANCE, duration - STEP_STARTUP_TICKS);
            beginBoost(dodge, side, duration, speed);
            dodgeCooldown = DODGE_COOLDOWN_TICKS;
            hurtMark = Integer.MIN_VALUE / 2;
            playSound(SoundEvents.PLAYER_ATTACK_SWEEP, .8F, 1.35F);
        }

        private void beginBackstep(LivingEntity target) {
            Vec3 away = position().subtract(target.position()).multiply(1, 0, 1).normalize();
            int duration = BACKSTEP_DURATION_TICKS;
            double speed = impulsePeak(BACKSTEP_DISTANCE, duration - STEP_STARTUP_TICKS);
            beginBoost(Action.BOOST_BACK, away, duration, speed);
            backstepCooldown = BACKSTEP_COOLDOWN_TICKS;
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

        /** 初速peakから毎tick STEP_DECAY で減衰して、ticks後までの総移動距離がdistanceになる初速を求める。 */
        private double impulsePeak(double distance, int ticks) {
            int n = Math.max(1, ticks);
            return distance * (1.0D - STEP_DECAY) / (1.0D - Math.pow(STEP_DECAY, n));
        }

        private int boostCost(int duration) {
            return duration * BOOST_COST_PER_TICK / (enraged ? 2 : 1); // 覚醒中はゲージ消費半分
        }

        private int dodgeCost() { return boostCost(DODGE_DURATION_TICKS); }

        private void beginBoost(Action next, Vec3 direction, int duration, double speed) {
            setAction(next); actionDuration = duration;
            boost = Math.max(0, boost - boostCost(duration));
            if (boost == 0) needsBoostRecovery = true;
            getNavigation().stop();
            boostDir = direction.normalize();
            boostPeak = speed * (enraged ? 1.15D : 1.0D);                                 // 覚醒: 機動力アップ
            boostSpeedCurrent = 0.0D;
            setDeltaMovement(0.0D, getDeltaMovement().y, 0.0D);
        }
        private void beginAttack(Action selected) {
            setAction(selected); actionTick = 0; hitThisSwing = false; swingConnected = false;
            entityData.set(ACTION_TICK, 0);
            LivingEntity target = getTarget();
            if (target != null) {
                Vec3 aim = target.getEyePosition().subtract(getEyePosition()).normalize();
                entityData.set(BEAM_DIRECTION, new Vector3f((float)aim.x, (float)aim.y, (float)aim.z));
            }
            getNavigation().stop(); setDeltaMovement(getDeltaMovement().multiply(.2, 1, .2));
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
                    // 2tickの溜めから最大速度へ一気に加速。BD中の誘導は維持する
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
                    // ステップ: 初速が最大で指数減衰(QB風)
                    boostSpeedCurrent = actionTick == startup + 1 ? boostPeak : boostSpeedCurrent * STEP_DECAY;
                }
                Vec3 motion = boostDir.scale(boostSpeedCurrent);
                setDeltaMovement(motion.x, getDeltaMovement().y, motion.z);
                boolean reachedEngagementRange = action == Action.BOOST_FORWARD && target != null
                        && actionTick >= 5
                        && distanceTo(target) <= MELEE_RANGE + 1.0D;
                if (actionTick >= actionDuration || reachedEngagementRange) setAction(Action.BOOST_END);
                return;
            }
            if (action == Action.BOOST_END) {
                // 慣性スライド: 急停止せず速度を減衰させながら滑る
                boostSpeedCurrent *= BOOST_SLIDE_DECAY;
                if (boostSpeedCurrent > 0.02D) {
                    Vec3 slide = boostDir.scale(boostSpeedCurrent);
                    setDeltaMovement(slide.x, getDeltaMovement().y, slide.z);
                }
                if (actionTick >= 10) setAction(Action.IDLE);
                return;
            }
            if (action == Action.RECOVER) {
                stopMoving();
                if (actionTick >= BOOST_RECOVERY_TICKS) {
                    boost = BOOST_CAPACITY;
                    needsBoostRecovery = false;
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
                if (actionTick >= MetalGeneralBeam.START_TICK + 5 && opponentRead.attackTelegraph()
                        && dodgeCooldown == 0 && boost >= dodgeCost()
                        && random.nextFloat() < (enraged ? .50F : .25F)) {
                    attackCooldown = ATTACK_COOLDOWN_TICKS;
                    cpuBrain.recordExecuted(HumanoidMachineCombatBrain.Intent.EVADE);
                    beginDodge();                // 射撃をステップでキャンセル
                    return;
                }
                if (MetalGeneralBeam.isFiring(action, actionTick) && (actionTick - MetalGeneralBeam.START_TICK) % MetalGeneralBeam.DAMAGE_INTERVAL == 0) {
                    damageAlongBeam();
                }
                if (actionTick == MetalGeneralBeam.START_TICK) playSound(SoundEvents.BEACON_POWER_SELECT, 1.4F, 1.8F);
                int duration = action == Action.WAIST_LEFT || action == Action.WAIST_RIGHT || action == Action.WAIST_PAIR ? 45 : 45;
                if (actionTick >= duration) finishAttack();
            }
        }

        private void trackBeam(LivingEntity target) {
            Vec3 desired = target.getEyePosition().subtract(getEyePosition()).normalize();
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
                            && victim.hurt(damageSources().mobAttack(MetalGeneralEntity.this), (float)damage)) hitThisPulse.add(victim);
                }
            }
        }

        private void finishAttack() {
            boolean slash = action == Action.SLASH_1 || action == Action.SLASH_2 || action == Action.SLASH_3;
            double scale = enraged ? .65D : 1.0D;
            if (slash && swingConnected && action != Action.SLASH_3) {
                attackCooldown = 2;                                          // 命中: 即次段へ連携
            } else if (slash) {
                attackCooldown = (int)(ATTACK_COOLDOWN_TICKS * 2 * scale);   // 空振り・締めは硬直
                meleeComboStep = 1;
            } else {
                attackCooldown = (int)(ATTACK_COOLDOWN_TICKS * scale);
            }
            setAction(Action.IDLE);
        }
        private void stopMoving() { combatNavigation.stop(MetalGeneralEntity.this, .3D); }
        @Override public boolean canUse() {
            LivingEntity target = getTarget();
            return isCombatTarget(target);
        }

        @Override public boolean canContinueToUse() {
            return canUse() && !isDeadOrDying();
        }

        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void tick() {
            tickCombatGoal();
            tickMovementPhase();
        }

        @Override public void stop() {
            if (getTarget() == null || !getTarget().isAlive()) resetCombatForNoTarget();
        }
    }
}
