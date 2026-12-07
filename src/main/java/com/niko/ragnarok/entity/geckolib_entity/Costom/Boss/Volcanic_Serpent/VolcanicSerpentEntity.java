package com.niko.ragnarok.entity.geckolib_entity.Costom.Boss.Volcanic_Serpent;

import com.niko.ragnarok.entity.Boss_Monster;
import com.niko.ragnarok.entity.RagnarokEntities;
import com.niko.ragnarok.entity.others.VolcanicSerpentPathNavigation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.TimeUtil;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.ResetUniversalAngerTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class VolcanicSerpentEntity extends Boss_Monster implements GeoEntity, NeutralMob {

    // 胴体12個 + 尻尾1個
    public static final int BODY_SEGMENT_COUNT = 12;
    public static final int TOTAL_PART_COUNT = BODY_SEGMENT_COUNT + 1;

    // 既存モデルの寸法を基準にした初期値
    public static final double HEAD_REAR_JOINT_OFFSET = 23.0D / 16.0D;
    // 頭部から最初の胴体の中心まで
    public static final double HEAD_TO_FIRST_BODY = 65.0D / 16.0D;
    // 胴体1個分の長さ
    public static final double BODY_SEGMENT_LENGTH = 84.0D / 16.0D;
    // 最後の胴体中心から尻尾中心まで
    public static final double LAST_BODY_TO_TAIL = 118.0D / 16.0D;

    // 攻撃状態定数
    public static final int ATTACK_NONE = 0;
    public static final int ATTACK_BITE = 1;
    public static final int ATTACK_ROAR = 2;
    public static final int ATTACK_BREATH = 3;
    public static final int ATTACK_CHARGE_AIM = 4;
    public static final int ATTACK_CHARGE_DASH = 5;
    public static final int ATTACK_JUMP_BITE = 6;

    private static final RawAnimation ANIM_ROAR =
            RawAnimation.begin().then("roar", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation ANIM_ATTACK1 =
            RawAnimation.begin().then("attack1", Animation.LoopType.PLAY_ONCE);
    private static final RawAnimation ANIM_ATTACK2 =
            RawAnimation.begin().then("attack2", Animation.LoopType.PLAY_ONCE);

    private static final UniformInt PERSISTENT_ANGER_TIME = TimeUtil.rangeOfSeconds(30, 45);

    private static final EntityDataAccessor<Optional<UUID>> FIRST_PART_UUID =
            SynchedEntityData.defineId(
                    VolcanicSerpentEntity.class,
                    EntityDataSerializers.OPTIONAL_UUID
            );

    private static final EntityDataAccessor<Integer> DATA_REMAINING_ANGER_TIME =
            SynchedEntityData.defineId(
                    VolcanicSerpentEntity.class,
                    EntityDataSerializers.INT
            );

    private static final EntityDataAccessor<Integer> ATTACK_STATE =
            SynchedEntityData.defineId(
                    VolcanicSerpentEntity.class,
                    EntityDataSerializers.INT
            );

    private final AnimatableInstanceCache cache =
            GeckoLibUtil.createInstanceCache(this);
    private boolean usingSwimNavigation;
    private boolean partsSpawned;
    private int breachCooldown;

    // 攻撃用クールダウン・戦闘テンポ管理
    private int globalAttackCooldown;
    private int roarCooldown;
    private int breathCooldown;
    private int chargeCooldown;
    private int jumpBiteCooldown;
    private int consecutiveBites;
    private int retreatTicks;
    private boolean preferLongRangeAfterAction;

    @Nullable
    private UUID persistentAngerTarget;

    public VolcanicSerpentEntity(
            EntityType<? extends VolcanicSerpentEntity> type,
            Level level
    ) {
        super(type, level);

        this.setPathfindingMalus(BlockPathTypes.WATER, 0.0F);
        this.setPathfindingMalus(BlockPathTypes.LAVA, 0.0F);
        this.setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 0.0F);
        this.setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, 0.0F);
        this.setPathfindingMalus(BlockPathTypes.BREACH, 4.0F);

        this.navigation = new VolcanicSerpentPathNavigation(this, level);
        this.moveControl = new SwimMoveControl(this);
        this.usingSwimNavigation = true;
        this.xpReward = 250;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 600.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.32D)
                .add(Attributes.ATTACK_DAMAGE, 18.0D)
                .add(Attributes.ARMOR, 8.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.FOLLOW_RANGE, 64.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(FIRST_PART_UUID, Optional.empty());
        this.entityData.define(DATA_REMAINING_ANGER_TIME, 0);
        this.entityData.define(ATTACK_STATE, ATTACK_NONE);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new SerpentCombatAttackGoal(this));
        this.goalSelector.addGoal(2, new SerpentMeleeChaseGoal(this, 1.2D, true));
        this.goalSelector.addGoal(3, new FluidBreachJumpGoal(this));
        this.goalSelector.addGoal(4, new SwimWanderGoal(this));
        this.goalSelector.addGoal(5, new FindFluidGoal(this));
        this.goalSelector.addGoal(6, new LandWanderGoal(this));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));

        // 中立ボス設定：攻撃された時だけ敵対する
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(
                2,
                new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, this::isAngryAt)
        );
        this.targetSelector.addGoal(3, new ResetUniversalAngerTargetGoal<>(this, false));
    }

    @Override
    public void tick() {
        super.tick();

        boolean inLiquid = this.isInFluid();
        int state = this.getAttackState();
        // 突進中・ジャンプ噛みつき中以外は液体内のみ無重力にする
        if (state != ATTACK_CHARGE_DASH && state != ATTACK_JUMP_BITE) {
            this.setNoGravity(inLiquid);
        }
        this.updateNavigationMode(inLiquid);

        // 初期スポーン時や水中遊泳時は yBodyRot のズレを防ぐ
        if (inLiquid || this.tickCount <= 2) {
            this.yBodyRot = this.getYRot();
            this.yBodyRotO = this.yRotO;
        }

        if (this.breachCooldown > 0) {
            this.breachCooldown--;
        }
        if (this.globalAttackCooldown > 0) {
            this.globalAttackCooldown--;
        }
        if (this.roarCooldown > 0) {
            this.roarCooldown--;
        }
        if (this.breathCooldown > 0) {
            this.breathCooldown--;
        }
        if (this.chargeCooldown > 0) {
            this.chargeCooldown--;
        }
        if (this.jumpBiteCooldown > 0) {
            this.jumpBiteCooldown--;
        }
        if (this.retreatTicks > 0) {
            this.retreatTicks--;
        }

        // 飛び出し中の空中では速度ベクトルに合わせて上下角を傾ける
        if (!inLiquid && !this.onGround() && state != ATTACK_CHARGE_AIM && state != ATTACK_BREATH && state != ATTACK_ROAR) {
            Vec3 motion = this.getDeltaMovement();
            double horiz = motion.horizontalDistance();
            if (horiz > 0.05D || Math.abs(motion.y) > 0.05D) {
                float airPitch = (float) (-Mth.atan2(motion.y, horiz) * Mth.RAD_TO_DEG);
                this.setXRot(Mth.rotLerp(0.25F, this.getXRot(), Mth.clamp(airPitch, -75.0F, 75.0F)));
            }
        } else if (!inLiquid && this.onGround() && state == ATTACK_NONE) {
            // 地上歩行時は頭の傾きを水平に戻す
            this.setXRot(Mth.rotLerp(0.25F, this.getXRot(), 0.0F));
        }

        if (!this.level().isClientSide) {
            this.updatePersistentAnger((ServerLevel) this.level(), true);
            this.ensurePartsExist();
        }
    }

    public int getAttackState() {
        return this.entityData.get(ATTACK_STATE);
    }

    public void setAttackState(int state) {
        this.entityData.set(ATTACK_STATE, state);
    }

    public boolean isInFluid() {
        return this.isInWater() || this.isInLava();
    }

    public static boolean isSerpentFluid(LevelReader level, BlockPos pos) {
        FluidState fluid = level.getFluidState(pos);
        return fluid.is(FluidTags.LAVA) || fluid.is(FluidTags.WATER);
    }

    /**
     * 頭の向きに沿った口先付近のワールド座標を返す
     */
    public Vec3 getMouthPosition() {
        Vec3 forward = Vec3.directionFromRotation(this.getXRot(), this.getYRot());
        return this.position().add(0.0D, 1.15D, 0.0D).add(forward.scale(3.8D));
    }

    private void updateNavigationMode(boolean inLiquid) {
        if (inLiquid == this.usingSwimNavigation) {
            return;
        }

        this.usingSwimNavigation = inLiquid;
        this.navigation.stop();
        if (inLiquid) {
            this.navigation = new VolcanicSerpentPathNavigation(this, this.level());
            this.moveControl = new SwimMoveControl(this);
        } else {
            this.navigation = new GroundPathNavigation(this, this.level());
            this.moveControl = new MoveControl(this);
        }
    }

    /**
     * 初回だけ胴体・尻尾を生成する（リロード時は既存パーツと再連結して二重生成を防ぐ）
     */
    private void ensurePartsExist() {
        if (this.getFirstPart() != null) {
            this.partsSpawned = true;
            return;
        }

        // ロード直後は別パーツのチャンク読み込みを少し待つ
        if (this.partsSpawned) {
            List<VolcanicSerpentPartEntity> existing = this.level().getEntitiesOfClass(
                    VolcanicSerpentPartEntity.class,
                    this.getBoundingBox().inflate(32.0D),
                    part -> this.getUUID().equals(part.getParentUUID()) && part.getBodyIndex() == 0
            );
            if (!existing.isEmpty()) {
                this.setFirstPartUUID(existing.get(0).getUUID());
                return;
            }
            if (this.tickCount < 60) {
                return;
            }
        }

        this.setFirstPartUUID(null);

        LivingEntity parent = this;

        for (int i = 0; i < TOTAL_PART_COUNT; i++) {
            VolcanicSerpentPartEntity part =
                    new VolcanicSerpentPartEntity(
                            RagnarokEntities.VOLCANIC_SERPENT_PART.get(),
                            this.level()
                    );

            part.setParent(parent);
            part.setBodyIndex(i);
            part.setTail(i == BODY_SEGMENT_COUNT);

            double followDistance;
            if (i == 0) {
                followDistance = HEAD_TO_FIRST_BODY;
            } else if (i == BODY_SEGMENT_COUNT) {
                followDistance = LAST_BODY_TO_TAIL;
            } else {
                followDistance = BODY_SEGMENT_LENGTH;
            }

            part.setFollowDistance((float) followDistance);
            part.setInitialPartPos(parent);

            if (!this.level().addFreshEntity(part)) {
                break;
            }

            if (i == 0) {
                this.setFirstPartUUID(part.getUUID());
            }

            parent = part;
        }

        this.partsSpawned = true;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        this.addPersistentAngerSaveData(tag);
        tag.putBoolean("PartsSpawned", this.partsSpawned);
        UUID firstPartUUID = this.getFirstPartUUID();
        if (firstPartUUID != null) {
            tag.putUUID("FirstPartUUID", firstPartUUID);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        this.readPersistentAngerSaveData(this.level(), tag);
        this.partsSpawned = tag.getBoolean("PartsSpawned");
        if (tag.hasUUID("FirstPartUUID")) {
            this.setFirstPartUUID(tag.getUUID("FirstPartUUID"));
            this.partsSpawned = true;
        }
    }

    @Override
    public int getMaxFallDistance() {
        return 12;
    }

    @Nullable
    public UUID getFirstPartUUID() {
        return this.entityData.get(FIRST_PART_UUID).orElse(null);
    }

    public void setFirstPartUUID(@Nullable UUID uuid) {
        this.entityData.set(
                FIRST_PART_UUID,
                Optional.ofNullable(uuid)
        );
    }

    @Nullable
    public VolcanicSerpentPartEntity getFirstPart() {
        UUID uuid = this.getFirstPartUUID();

        if (uuid == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return null;
        }

        if (serverLevel.getEntity(uuid) instanceof VolcanicSerpentPartEntity part && !part.isRemoved()) {
            return part;
        }

        return null;
    }

    @Override
    public void travel(Vec3 travelVector) {
        if (this.isEffectiveAi() && this.isInFluid()) {
            this.moveRelative(this.getSpeed() * 0.22F, travelVector);
            this.move(MoverType.SELF, this.getDeltaMovement());
            this.setDeltaMovement(this.getDeltaMovement().scale(0.84D));
            this.calculateEntityAnimation(false);
        } else {
            super.travel(travelVector);
        }
    }

    @Override
    public float getWalkTargetValue(BlockPos pos, LevelReader level) {
        if (isSerpentFluid(level, pos)) {
            return 10.0F;
        }
        return this.isInFluid() ? -1.0F : 0.0F;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public MobType getMobType() {
        return MobType.UNDEAD;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean damaged = super.hurt(source, amount);
        if (damaged && !this.level().isClientSide
                && source.getEntity() instanceof LivingEntity attacker
                && attacker != this
                && !(attacker instanceof VolcanicSerpentPartEntity)) {
            if (!(attacker instanceof Player player && (player.isCreative() || player.isSpectator()))) {
                this.setTarget(attacker);
                this.setPersistentAngerTarget(attacker.getUUID());
                this.startPersistentAngerTimer();
            }
        }
        return damaged;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.FALL)
                || super.isInvulnerableTo(source);
    }

    // --------------------------------------------------
    // NeutralMob
    // --------------------------------------------------

    @Override
    public int getRemainingPersistentAngerTime() {
        return this.entityData.get(DATA_REMAINING_ANGER_TIME);
    }

    @Override
    public void setRemainingPersistentAngerTime(int time) {
        this.entityData.set(DATA_REMAINING_ANGER_TIME, time);
    }

    @Nullable
    @Override
    public UUID getPersistentAngerTarget() {
        return this.persistentAngerTarget;
    }

    @Override
    public void setPersistentAngerTarget(@Nullable UUID target) {
        this.persistentAngerTarget = target;
    }

    @Override
    public void startPersistentAngerTimer() {
        this.setRemainingPersistentAngerTime(PERSISTENT_ANGER_TIME.sample(this.random));
    }

    // --------------------------------------------------
    // GeckoLib Animations
    // --------------------------------------------------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "attack_controller", 0, state -> PlayState.STOP)
                .triggerableAnim("attack1", ANIM_ATTACK1)
                .triggerableAnim("roar", ANIM_ROAR)
                .triggerableAnim("attack2", ANIM_ATTACK2));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }

    // --------------------------------------------------
    // 向き合わせ・ダメージ共通ヘルパー
    // --------------------------------------------------

    private void faceTargetSmoothly(LivingEntity target, float maxYawTurn, float maxPitchTurn) {
        double dx = target.getX() - this.getX();
        double dy = target.getY(0.5D) - this.getY(0.5D);
        double dz = target.getZ() - this.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);

        if (horiz > 0.05D) {
            float targetYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
            float yaw = rotLerpAngle(this.getYRot(), targetYaw, maxYawTurn);
            this.setYRot(yaw);
            this.yBodyRot = yaw;
            this.setYHeadRot(yaw);
        }

        float targetPitch = Mth.clamp((float) (-Mth.atan2(dy, horiz) * Mth.RAD_TO_DEG), -70.0F, 70.0F);
        this.setXRot(rotLerpAngle(this.getXRot(), targetPitch, maxPitchTurn));
        this.getLookControl().setLookAt(target, maxYawTurn, maxPitchTurn);
    }

    private static float rotLerpAngle(float current, float target, float maxDelta) {
        float diff = Mth.clamp(Mth.wrapDegrees(target - current), -maxDelta, maxDelta);
        return current + diff;
    }

    private boolean isValidAttackTarget(@Nullable LivingEntity entity) {
        return entity != null
                && entity.isAlive()
                && entity != this
                && !(entity instanceof VolcanicSerpentPartEntity)
                && !this.isAlliedTo(entity);
    }

    /**
     * 3D空間（上昇・降下・旋回）を直接制御するSwimMoveControl
     */
    private static class SwimMoveControl extends MoveControl {
        private final VolcanicSerpentEntity serpent;

        private SwimMoveControl(VolcanicSerpentEntity serpent) {
            super(serpent);
            this.serpent = serpent;
        }

        @Override
        public void tick() {
            if (this.operation != Operation.MOVE_TO) {
                this.serpent.setSpeed(0.0F);
                this.serpent.setXxa(0.0F);
                this.serpent.setYya(0.0F);
                this.serpent.setZza(0.0F);
                return;
            }

            double dx = this.wantedX - this.serpent.getX();
            double dy = this.wantedY - this.serpent.getY();
            double dz = this.wantedZ - this.serpent.getZ();
            double distSqr = dx * dx + dy * dy + dz * dz;

            if (distSqr < 0.25D) {
                this.serpent.setXxa(0.0F);
                this.serpent.setYya(0.0F);
                this.serpent.setZza(0.0F);
                this.operation = Operation.WAIT;
                return;
            }

            double horizontalDist = Math.sqrt(dx * dx + dz * dz);
            double totalDist = Math.sqrt(distSqr);

            float alignFactor = 1.0F;
            if (horizontalDist > 0.2D) {
                float targetYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
                float yawDiff = Math.abs(Mth.wrapDegrees(targetYaw - this.serpent.getYRot()));
                float newYaw = this.rotlerp(this.serpent.getYRot(), targetYaw, 12.0F);
                this.serpent.setYRot(newYaw);
                this.serpent.yBodyRot = newYaw;
                this.serpent.setYHeadRot(newYaw);

                alignFactor = Mth.clamp(Mth.cos(yawDiff * Mth.DEG_TO_RAD), 0.15F, 1.0F);
            }

            float targetPitch = (float) (-Mth.atan2(dy, horizontalDist) * Mth.RAD_TO_DEG);
            targetPitch = Mth.clamp(targetPitch, -75.0F, 75.0F);
            this.serpent.setXRot(this.rotlerp(this.serpent.getXRot(), targetPitch, 8.0F));

            float moveSpeed = (float) (this.speedModifier * this.serpent.getAttributeValue(Attributes.MOVEMENT_SPEED));
            this.serpent.setSpeed(moveSpeed);
            this.serpent.setXxa(0.0F);
            this.serpent.setYya((float) (dy / totalDist));
            this.serpent.setZza((float) (horizontalDist / totalDist) * alignFactor);
        }
    }

    /**
     * ボス5種攻撃の統括ゴール
     * 1: かみつき(attack1 / 17.6tick発動)
     * 2: 咆哮(roar / 10tick目に音・周囲を強く吹き飛ばす・ダメージなし)
     * 3: ブレス(attack2 / 10~50tick噴射・外標的時は水面へ顔出し)
     * 4: 5tick照準 → 直線突進(液体外では重力適用)
     * 5: ジャンプ噛みつき(噛みつきの派生 / attack1)
     */
    private static class SerpentCombatAttackGoal extends Goal {
        private final VolcanicSerpentEntity serpent;
        private int activeType = ATTACK_NONE;
        private int ticks;
        private int jumpSubTicks;
        private int breathSubTicks;
        private boolean ascendingForJump;
        private boolean ascendingForBreath;
        private Vec3 chargeDir = Vec3.ZERO;
        private final Set<Integer> chargeHitIds = new HashSet<>();

        private SerpentCombatAttackGoal(VolcanicSerpentEntity serpent) {
            this.serpent = serpent;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean isInterruptable() {
            return false;
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.serpent.getTarget();
            if (target == null || !target.isAlive() || !EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)) {
                return false;
            }
            if (this.serpent.globalAttackCooldown > 0) {
                return false;
            }

            // 距離を取る動作中は10ブロック以上離れるまで近接噛みつきを抑制する
            if (this.serpent.retreatTicks > 0 && this.serpent.distanceToSqr(target) < 100.0D) {
                return false;
            }

            int chosen = this.selectAttack(target);
            if (chosen == ATTACK_NONE) {
                return false;
            }

            this.activeType = chosen;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity target = this.serpent.getTarget();
            if (this.activeType == ATTACK_NONE) {
                return false;
            }
            if (target == null || !target.isAlive()) {
                return this.ticks < 10;
            }

            return switch (this.activeType) {
                case ATTACK_BITE -> this.ticks < 18;
                case ATTACK_ROAR -> this.ticks < 35;
                case ATTACK_BREATH -> this.ascendingForBreath || this.breathSubTicks < 60;
                case ATTACK_CHARGE_AIM -> this.ticks < 25;
                case ATTACK_JUMP_BITE -> this.ascendingForJump || this.jumpSubTicks < 18;
                default -> false;
            };
        }

        @Override
        public void start() {
            this.ticks = 0;
            this.jumpSubTicks = 0;
            this.breathSubTicks = 0;
            this.ascendingForJump = false;
            this.ascendingForBreath = false;
            this.chargeDir = Vec3.ZERO;
            this.chargeHitIds.clear();
            this.serpent.retreatTicks = 0;
            this.serpent.getNavigation().stop();

            if (this.activeType == ATTACK_JUMP_BITE) {
                if (this.serpent.isInFluid()
                        && isSerpentFluid(this.serpent.level(), this.serpent.blockPosition().above(2))) {
                    this.ascendingForJump = true;
                    this.serpent.setAttackState(ATTACK_NONE);
                } else {
                    this.beginJumpBiteLaunch();
                }
            } else if (this.activeType == ATTACK_BREATH) {
                LivingEntity target = this.serpent.getTarget();
                boolean targetOutsideFluid = target != null && !target.isInWater() && !target.isInLava();
                boolean headSubmerged = isSerpentFluid(this.serpent.level(), this.serpent.blockPosition().above(1))
                        || isSerpentFluid(this.serpent.level(), BlockPos.containing(this.serpent.getMouthPosition()));
                if (this.serpent.isInFluid() && targetOutsideFluid && headSubmerged) {
                    this.ascendingForBreath = true;
                    this.serpent.setAttackState(ATTACK_NONE);
                } else {
                    this.serpent.setAttackState(ATTACK_BREATH);
                    this.serpent.triggerAnim("attack_controller", "attack2");
                }
            } else {
                this.serpent.setAttackState(this.activeType);
                if (this.activeType == ATTACK_BITE) {
                    this.serpent.triggerAnim("attack_controller", "attack1");
                } else if (this.activeType == ATTACK_ROAR) {
                    this.serpent.triggerAnim("attack_controller", "roar");
                }
            }
        }

        @Override
        public void stop() {
            int finishedType = this.activeType;
            this.serpent.setAttackState(ATTACK_NONE);
            this.serpent.setNoGravity(this.serpent.isInFluid());
            this.serpent.setSpeed(0.0F);
            this.serpent.setXxa(0.0F);
            this.serpent.setYya(0.0F);
            this.serpent.setZza(0.0F);
            this.serpent.getNavigation().stop();

            if (finishedType == ATTACK_ROAR) {
                // 咆哮で吹き飛ばした直後は短時間で突進やジャンプ噛みつきへ繋げる
                this.serpent.globalAttackCooldown = 8;
                this.serpent.preferLongRangeAfterAction = true;
                this.serpent.consecutiveBites = 0;
            } else {
                this.serpent.globalAttackCooldown = 14 + this.serpent.getRandom().nextInt(10);
                if (finishedType != ATTACK_BITE) {
                    this.serpent.preferLongRangeAfterAction = false;
                }
            }

            this.activeType = ATTACK_NONE;
        }

        @Override
        public void tick() {
            LivingEntity target = this.serpent.getTarget();
            if (target == null) {
                this.ticks++;
                return;
            }

            switch (this.activeType) {
                case ATTACK_BITE -> this.tickBite(target);
                case ATTACK_ROAR -> this.tickRoar(target);
                case ATTACK_BREATH -> this.tickBreath(target);
                case ATTACK_CHARGE_AIM -> this.tickCharge(target);
                case ATTACK_JUMP_BITE -> this.tickJumpBite(target);
            }

            this.ticks++;
        }

        private int selectAttack(LivingEntity target) {
            double distSqr = this.serpent.distanceToSqr(target);
            double dy = target.getY() - this.serpent.getY();
            RandomSource rand = this.serpent.getRandom();

            // 1. 相手が液面の上にいるならジャンプ噛みつき優先
            if (this.serpent.jumpBiteCooldown <= 0 && distSqr >= 16.0D && distSqr <= 324.0D) {
                boolean targetAboveFluid = this.serpent.isInFluid() && !target.isInWater() && !target.isInLava() && dy > 0.3D;
                if (targetAboveFluid && rand.nextInt(2) == 0) {
                    return ATTACK_JUMP_BITE;
                }
            }

            // 2. 近距離 (8ブロック以内) でも単調に噛みつき続けないよう制御
            if (distSqr <= 64.0D) {
                // 吹き飛ばし後・距離取り後で間合いが開かなかった場合でも、近距離咆哮や派生を優先
                if (this.serpent.roarCooldown <= 0 && (this.serpent.consecutiveBites >= 1 || rand.nextInt(3) == 0)) {
                    return ATTACK_ROAR;
                }

                // 2回噛みついた、または一定の確率で一度距離を取ってから突進/ジャンプ噛みつきへ移行
                boolean hasMidRangeSkill = this.serpent.chargeCooldown <= 0
                        || this.serpent.jumpBiteCooldown <= 0
                        || this.serpent.breathCooldown <= 0;
                if (hasMidRangeSkill && (this.serpent.consecutiveBites >= 2 || rand.nextInt(3) == 0)) {
                    this.serpent.consecutiveBites = 0;
                    this.serpent.retreatTicks = 32;
                    this.serpent.preferLongRangeAfterAction = true;
                    return ATTACK_NONE;
                }

                // 近〜中距離の噛みつき派生：ジャンプ噛みつき
                if (this.serpent.jumpBiteCooldown <= 0 && distSqr >= 12.0D && rand.nextInt(3) == 0) {
                    this.serpent.consecutiveBites = 0;
                    return ATTACK_JUMP_BITE;
                }

                if (distSqr <= 52.0D) {
                    this.serpent.consecutiveBites++;
                    return ATTACK_BITE;
                }
            } else {
                this.serpent.consecutiveBites = 0;
            }

            // 3. 中・遠距離（8ブロック超）：突進 / ジャンプ噛みつき / ブレス を状況に応じて選択
            List<Integer> candidates = new ArrayList<>();
            if (this.serpent.chargeCooldown <= 0 && distSqr >= 42.0D && distSqr <= 900.0D) {
                candidates.add(ATTACK_CHARGE_AIM);
                if (this.serpent.preferLongRangeAfterAction) {
                    candidates.add(ATTACK_CHARGE_AIM);
                }
            }
            if (this.serpent.jumpBiteCooldown <= 0 && distSqr >= 25.0D && distSqr <= 324.0D) {
                candidates.add(ATTACK_JUMP_BITE);
                if (this.serpent.preferLongRangeAfterAction) {
                    candidates.add(ATTACK_JUMP_BITE);
                }
            }
            if (this.serpent.breathCooldown <= 0 && distSqr >= 30.0D && distSqr <= 484.0D) {
                candidates.add(ATTACK_BREATH);
            }
            if (this.serpent.roarCooldown <= 0 && distSqr <= 144.0D && !this.serpent.preferLongRangeAfterAction) {
                candidates.add(ATTACK_ROAR);
            }

            if (!candidates.isEmpty()) {
                return candidates.get(rand.nextInt(candidates.size()));
            }

            return ATTACK_NONE;
        }

        // --------------------------------------------------
        // 1. かみつき攻撃 (attack1 / 17.6tick -> 18tick目発動)
        // --------------------------------------------------
        private void tickBite(LivingEntity target) {
            this.serpent.faceTargetSmoothly(target, 18.0F, 12.0F);
            this.serpent.getMoveControl().setWantedPosition(
                    target.getX(),
                    target.getY(),
                    target.getZ(),
                    1.2D
            );

            if (this.ticks == 9) {
                this.serpent.level().playSound(
                        null,
                        this.serpent.blockPosition(),
                        SoundEvents.BLAZE_AMBIENT,
                        SoundSource.HOSTILE,
                        1.4F,
                        0.65F
                );
            }

            if (this.ticks == 17) {
                this.performBiteDamage(target, 1.0F, 1.0D);
            }
        }

        private void performBiteDamage(LivingEntity primaryTarget, float damageScale, double knockbackStrength) {
            Vec3 mouth = this.serpent.getMouthPosition();
            AABB biteBox = new AABB(mouth, mouth).inflate(3.4D)
                    .minmax(this.serpent.getBoundingBox().inflate(2.2D));

            float baseDamage = (float) this.serpent.getAttributeValue(Attributes.ATTACK_DAMAGE) * damageScale;
            List<LivingEntity> victims = this.serpent.level().getEntitiesOfClass(
                    LivingEntity.class,
                    biteBox,
                    this.serpent::isValidAttackTarget
            );

            if (victims.isEmpty() && this.serpent.distanceToSqr(primaryTarget) <= 56.0D) {
                victims = List.of(primaryTarget);
            }

            for (LivingEntity victim : victims) {
                if (victim.hurt(this.serpent.damageSources().mobAttack(this.serpent), baseDamage)) {
                    double dx = victim.getX() - this.serpent.getX();
                    double dz = victim.getZ() - this.serpent.getZ();
                    double len = Math.max(0.01D, Math.sqrt(dx * dx + dz * dz));
                    victim.knockback(knockbackStrength, -dx / len, -dz / len);
                }
            }

            this.serpent.level().playSound(
                    null,
                    mouth.x, mouth.y, mouth.z,
                    SoundEvents.EVOKER_FANGS_ATTACK,
                    SoundSource.HOSTILE,
                    1.8F,
                    0.65F
            );
            this.serpent.level().playSound(
                    null,
                    mouth.x, mouth.y, mouth.z,
                    SoundEvents.PHANTOM_BITE,
                    SoundSource.HOSTILE,
                    1.8F,
                    0.6F
            );
        }

        // --------------------------------------------------
        // 2. 咆哮 (roar / 10tick目に音・ダメージ無しで遠くまで吹き飛ばす)
        // --------------------------------------------------
        private void tickRoar(LivingEntity target) {
            this.serpent.faceTargetSmoothly(target, 10.0F, 8.0F);
            this.serpent.setDeltaMovement(this.serpent.getDeltaMovement().scale(0.7D));
            this.serpent.setSpeed(0.0F);
            this.serpent.setXxa(0.0F);
            this.serpent.setYya(0.0F);
            this.serpent.setZza(0.0F);

            if (this.ticks == 10) {
                Vec3 mouth = this.serpent.getMouthPosition();
                this.serpent.level().playSound(
                        null,
                        mouth.x, mouth.y, mouth.z,
                        SoundEvents.ENDER_DRAGON_GROWL,
                        SoundSource.HOSTILE,
                        3.5F,
                        0.72F
                );
                this.serpent.level().playSound(
                        null,
                        mouth.x, mouth.y, mouth.z,
                        SoundEvents.RAVAGER_ROAR,
                        SoundSource.HOSTILE,
                        3.0F,
                        0.6F
                );

                if (this.serpent.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.LAVA, mouth.x, mouth.y, mouth.z, 30, 2.0D, 1.2D, 2.0D, 0.2D);
                    serverLevel.sendParticles(ParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, 50, 2.5D, 1.5D, 2.5D, 0.18D);
                    serverLevel.sendParticles(ParticleTypes.EXPLOSION, mouth.x, mouth.y, mouth.z, 4, 1.5D, 1.0D, 1.5D, 0.0D);
                    // 360度の強い衝撃波リング
                    for (int i = 0; i < 40; i++) {
                        double angle = (Math.PI * 2.0D * i) / 40.0D;
                        double vx = Math.cos(angle) * 1.2D;
                        double vz = Math.sin(angle) * 1.2D;
                        serverLevel.sendParticles(ParticleTypes.CLOUD, this.serpent.getX(), this.serpent.getY(0.5D), this.serpent.getZ(), 0, vx, 0.12D, vz, 1.0D);
                        serverLevel.sendParticles(ParticleTypes.FLAME, this.serpent.getX(), this.serpent.getY(0.5D), this.serpent.getZ(), 0, vx * 1.35D, 0.14D, vz * 1.35D, 1.0D);
                    }
                }

                // 周囲16ブロックのモブ・プレイヤーをダメージなしで大きく吹き飛ばす
                List<LivingEntity> nearby = this.serpent.level().getEntitiesOfClass(
                        LivingEntity.class,
                        this.serpent.getBoundingBox().inflate(16.0D),
                        e -> this.serpent.isValidAttackTarget(e)
                                && !(e instanceof Player p && (p.isCreative() || p.isSpectator()))
                );
                for (LivingEntity entity : nearby) {
                    double dx = entity.getX() - this.serpent.getX();
                    double dz = entity.getZ() - this.serpent.getZ();
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist > 17.5D) {
                        continue;
                    }
                    double nx = dist > 0.01D ? dx / dist : 0.0D;
                    double nz = dist > 0.01D ? dz / dist : 1.0D;

                    double factor = 1.0D - Mth.clamp(dist / 17.5D, 0.0D, 1.0D);
                    double strength = Mth.lerp(factor, 1.8D, 3.6D);
                    double lift = Mth.lerp(factor, 0.65D, 1.15D);
                    entity.setDeltaMovement(
                            nx * strength,
                            Math.max(entity.getDeltaMovement().y, 0.0D) + lift,
                            nz * strength
                    );
                    entity.hasImpulse = true;
                    entity.hurtMarked = true;
                }

                this.serpent.roarCooldown = 140 + this.serpent.getRandom().nextInt(80);
            }
        }

        // --------------------------------------------------
        // 3. ブレス攻撃 (attack2 / 10tick〜50tickで噴射・外標的時は顔出し)
        // --------------------------------------------------
        private void tickBreath(LivingEntity target) {
            if (this.ascendingForBreath) {
                this.serpent.faceTargetSmoothly(target, 16.0F, 14.0F);
                this.serpent.getMoveControl().setWantedPosition(
                        target.getX(),
                        this.serpent.getY() + 4.5D,
                        target.getZ(),
                        1.45D
                );

                Vec3 mouth = this.serpent.getMouthPosition();
                boolean headClear = !isSerpentFluid(this.serpent.level(), BlockPos.containing(mouth))
                        && !isSerpentFluid(this.serpent.level(), this.serpent.blockPosition().above(1));
                if (headClear || this.ticks >= 32) {
                    this.ascendingForBreath = false;
                    this.breathSubTicks = 0;
                    this.serpent.setAttackState(ATTACK_BREATH);
                    this.serpent.triggerAnim("attack_controller", "attack2");
                }
                return;
            }

            this.serpent.faceTargetSmoothly(target, 6.0F, 5.5F);
            this.serpent.setSpeed(0.0F);
            this.serpent.setXxa(0.0F);
            this.serpent.setYya(0.0F);
            this.serpent.setZza(0.0F);

            Vec3 motion = this.serpent.getDeltaMovement();
            if (this.serpent.isInFluid() && !target.isInWater() && !target.isInLava()) {
                Vec3 mouth = this.serpent.getMouthPosition();
                if (isSerpentFluid(this.serpent.level(), BlockPos.containing(mouth))
                        || isSerpentFluid(this.serpent.level(), this.serpent.blockPosition().above(1))) {
                    this.serpent.setDeltaMovement(motion.x * 0.7D, 0.22D, motion.z * 0.7D);
                } else {
                    this.serpent.setDeltaMovement(motion.x * 0.65D, 0.02D, motion.z * 0.65D);
                }
            } else {
                this.serpent.setDeltaMovement(motion.scale(0.75D));
            }

            if (this.breathSubTicks == 2) {
                this.serpent.level().playSound(
                        null,
                        this.serpent.blockPosition(),
                        SoundEvents.BLAZE_AMBIENT,
                        SoundSource.HOSTILE,
                        2.2F,
                        0.55F
                );
            }

            if (this.breathSubTicks == 10) {
                Vec3 mouth = this.serpent.getMouthPosition();
                this.serpent.level().playSound(
                        null,
                        mouth.x, mouth.y, mouth.z,
                        SoundEvents.GHAST_SHOOT,
                        SoundSource.HOSTILE,
                        2.6F,
                        0.65F
                );
            }

            if (this.breathSubTicks >= 10 && this.breathSubTicks <= 50) {
                Vec3 mouth = this.serpent.getMouthPosition();
                Vec3 dir = Vec3.directionFromRotation(this.serpent.getXRot(), this.serpent.getYRot()).normalize();

                if (this.serpent.level() instanceof ServerLevel serverLevel) {
                    this.spawnFlashyBreathParticles(serverLevel, mouth, dir);
                }

                if (this.breathSubTicks % 2 == 0) {
                    this.serpent.level().playSound(
                            null,
                            mouth.x, mouth.y, mouth.z,
                            SoundEvents.BLAZE_SHOOT,
                            SoundSource.HOSTILE,
                            1.5F,
                            0.65F + this.serpent.getRandom().nextFloat() * 0.25F
                    );
                }

                if (this.breathSubTicks % 4 == 0) {
                    this.applyBreathConeDamage(mouth, dir);
                }
            }

            if (this.breathSubTicks == 50) {
                this.serpent.breathCooldown = 140 + this.serpent.getRandom().nextInt(80);
            }

            this.breathSubTicks++;
        }

        private void spawnFlashyBreathParticles(ServerLevel serverLevel, Vec3 mouth, Vec3 dir) {
            RandomSource rand = this.serpent.getRandom();

            for (int i = 0; i < 12; i++) {
                double speed = 1.05D + rand.nextDouble() * 0.45D;
                double vx = dir.x * speed + (rand.nextDouble() - 0.5D) * 0.32D;
                double vy = dir.y * speed + (rand.nextDouble() - 0.5D) * 0.28D;
                double vz = dir.z * speed + (rand.nextDouble() - 0.5D) * 0.32D;
                serverLevel.sendParticles(ParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, 0, vx, vy, vz, 1.0D);
            }

            for (int i = 0; i < 4; i++) {
                double vx = dir.x * 1.05D + (rand.nextDouble() - 0.5D) * 0.35D;
                double vy = dir.y * 1.05D + (rand.nextDouble() - 0.5D) * 0.3D + 0.08D;
                double vz = dir.z * 1.05D + (rand.nextDouble() - 0.5D) * 0.35D;
                serverLevel.sendParticles(ParticleTypes.LAVA, mouth.x, mouth.y, mouth.z, 0, vx, vy, vz, 1.0D);
                serverLevel.sendParticles(ParticleTypes.LARGE_SMOKE, mouth.x, mouth.y, mouth.z, 0, vx * 0.75D, vy * 0.75D, vz * 0.75D, 1.0D);
            }

            if (this.breathSubTicks % 2 == 0) {
                Vec3 end = mouth.add(dir.scale(16.0D));
                HitResult hit = serverLevel.clip(new ClipContext(
                        mouth,
                        end,
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.ANY,
                        this.serpent
                ));
                Vec3 impactPos = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : end;

                double maxDist = Math.max(2.0D, impactPos.distanceTo(mouth));
                for (double d = 3.0D; d < maxDist; d += 3.5D) {
                    Vec3 pt = mouth.add(dir.scale(d));
                    double swirlAngle = (this.breathSubTicks * 0.7D) + d;
                    double ox = Math.cos(swirlAngle) * 0.7D;
                    double oz = Math.sin(swirlAngle) * 0.7D;
                    serverLevel.sendParticles(
                            ParticleTypes.FLAME,
                            pt.x + ox, pt.y + (rand.nextDouble() - 0.5D) * 0.8D, pt.z + oz,
                            2, 0.35D, 0.35D, 0.35D, 0.08D
                    );
                }

                if (hit.getType() != HitResult.Type.MISS && this.breathSubTicks % 4 == 0) {
                    serverLevel.sendParticles(ParticleTypes.EXPLOSION, impactPos.x, impactPos.y + 0.3D, impactPos.z, 1, 0.3D, 0.3D, 0.3D, 0.0D);
                    serverLevel.sendParticles(ParticleTypes.FLAME, impactPos.x, impactPos.y + 0.3D, impactPos.z, 10, 1.0D, 0.6D, 1.0D, 0.14D);
                    serverLevel.sendParticles(ParticleTypes.LAVA, impactPos.x, impactPos.y + 0.3D, impactPos.z, 6, 0.8D, 0.5D, 0.8D, 0.12D);
                }
            }
        }

        private void applyBreathConeDamage(Vec3 mouth, Vec3 dir) {
            double range = 16.0D;
            AABB sweepBox = new AABB(mouth, mouth.add(dir.scale(range))).inflate(3.5D);

            List<LivingEntity> candidates = this.serpent.level().getEntitiesOfClass(
                    LivingEntity.class,
                    sweepBox,
                    this.serpent::isValidAttackTarget
            );

            for (LivingEntity entity : candidates) {
                Vec3 center = entity.position().add(0.0D, entity.getBbHeight() * 0.5D, 0.0D);
                Vec3 toEntity = center.subtract(mouth);
                double dist = toEntity.length();
                if (dist > range) {
                    continue;
                }

                double dot = dist < 0.01D ? 1.0D : toEntity.normalize().dot(dir);
                if (dot < 0.84D && dist > 3.0D) {
                    continue;
                }

                HitResult blockHit = this.serpent.level().clip(new ClipContext(
                        mouth,
                        center,
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,
                        this.serpent
                ));
                if (blockHit.getType() != HitResult.Type.MISS) {
                    continue;
                }

                entity.hurt(this.serpent.damageSources().mobAttack(this.serpent), 5.0F);
                entity.setSecondsOnFire(4);
            }
        }

        // --------------------------------------------------
        // 4. 狙いを定めた5tick後直線状に突進する攻撃（液体外では重力適用）
        // --------------------------------------------------
        private void tickCharge(LivingEntity target) {
            // tick 0..4 (計5tick): ターゲットへ素早く向き直って狙いを定める
            if (this.ticks < 5) {
                this.serpent.setAttackState(ATTACK_CHARGE_AIM);
                this.serpent.faceTargetSmoothly(target, 60.0F, 40.0F);
                this.serpent.setDeltaMovement(this.serpent.getDeltaMovement().scale(0.5D));
                this.serpent.setSpeed(0.0F);
                this.serpent.setXxa(0.0F);
                this.serpent.setYya(0.0F);
                this.serpent.setZza(0.0F);

                if (this.serpent.level() instanceof ServerLevel serverLevel) {
                    Vec3 mouth = this.serpent.getMouthPosition();
                    serverLevel.sendParticles(ParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, 6, 0.5D, 0.5D, 0.5D, 0.06D);
                }
                return;
            }

            boolean inFluid = this.serpent.isInFluid();
            double dashSpeed = inFluid ? 1.6D : 1.45D;

            // 5tick目：直線突進の方向をロックして発射
            if (this.ticks == 5) {
                Vec3 toTarget = target.position().add(0.0D, target.getBbHeight() * 0.45D, 0.0D)
                        .subtract(this.serpent.position().add(0.0D, 1.0D, 0.0D));
                if (toTarget.lengthSqr() < 1.0E-4D) {
                    toTarget = Vec3.directionFromRotation(this.serpent.getXRot(), this.serpent.getYRot());
                }
                Vec3 dir = toTarget.normalize();

                if (!inFluid && dir.y < 0.12D) {
                    dir = new Vec3(dir.x, 0.12D, dir.z).normalize();
                }

                this.chargeDir = dir;
                this.serpent.setAttackState(ATTACK_CHARGE_DASH);
                this.serpent.chargeCooldown = 100 + this.serpent.getRandom().nextInt(60);
                this.serpent.setDeltaMovement(this.chargeDir.scale(dashSpeed));

                this.serpent.level().playSound(
                        null,
                        this.serpent.blockPosition(),
                        SoundEvents.RAVAGER_ROAR,
                        SoundSource.HOSTILE,
                        2.0F,
                        0.9F
                );
            }

            this.serpent.setSpeed(0.0F);
            this.serpent.setXxa(0.0F);
            this.serpent.setYya(0.0F);
            this.serpent.setZza(0.0F);

            if (inFluid) {
                this.serpent.setNoGravity(true);
                this.serpent.setDeltaMovement(this.chargeDir.scale(dashSpeed));
            } else {
                this.serpent.setNoGravity(false);
                if (this.ticks > 5) {
                    double currentVy = this.serpent.getDeltaMovement().y;
                    this.serpent.setDeltaMovement(
                            this.chargeDir.x * dashSpeed,
                            currentVy,
                            this.chargeDir.z * dashSpeed
                    );
                }
            }

            Vec3 motion = this.serpent.getDeltaMovement();
            float dashYaw = (float) (Mth.atan2(this.chargeDir.z, this.chargeDir.x) * Mth.RAD_TO_DEG) - 90.0F;
            double horiz = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
            float dashPitch = (float) (-Mth.atan2(motion.y, horiz) * Mth.RAD_TO_DEG);

            this.serpent.setYRot(dashYaw);
            this.serpent.yBodyRot = dashYaw;
            this.serpent.setYHeadRot(dashYaw);
            this.serpent.setXRot(Mth.clamp(dashPitch, -75.0F, 75.0F));

            if (this.serpent.level() instanceof ServerLevel serverLevel) {
                Vec3 mouth = this.serpent.getMouthPosition();
                serverLevel.sendParticles(ParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, 5, 0.6D, 0.6D, 0.6D, 0.05D);
            }

            AABB impactBox = this.serpent.getBoundingBox().inflate(1.8D)
                    .minmax(new AABB(this.serpent.getMouthPosition(), this.serpent.getMouthPosition()).inflate(2.2D));
            List<LivingEntity> hitEntities = this.serpent.level().getEntitiesOfClass(
                    LivingEntity.class,
                    impactBox,
                    e -> this.serpent.isValidAttackTarget(e) && !this.chargeHitIds.contains(e.getId())
            );
            for (LivingEntity victim : hitEntities) {
                this.chargeHitIds.add(victim.getId());
                if (victim.hurt(this.serpent.damageSources().mobAttack(this.serpent), 24.0F)) {
                    victim.knockback(1.8D, -this.chargeDir.x, -this.chargeDir.z);
                    victim.setDeltaMovement(victim.getDeltaMovement().add(0.0D, 0.35D, 0.0D));
                }
            }

            if (this.ticks >= 8 && this.serpent.horizontalCollision) {
                this.ticks = 25;
            }
        }

        // --------------------------------------------------
        // 5. ジャンプ噛みつき (噛みつき攻撃の派生 / attack1)
        // --------------------------------------------------
        private void tickJumpBite(LivingEntity target) {
            if (this.ascendingForJump) {
                this.serpent.faceTargetSmoothly(target, 16.0F, 16.0F);
                this.serpent.getMoveControl().setWantedPosition(
                        target.getX(),
                        this.serpent.getY() + 5.0D,
                        target.getZ(),
                        1.45D
                );

                boolean nearSurface = !this.serpent.isInFluid()
                        || !isSerpentFluid(this.serpent.level(), this.serpent.blockPosition().above(2));
                if (nearSurface || this.ticks >= 28) {
                    this.ascendingForJump = false;
                    this.beginJumpBiteLaunch();
                }
                return;
            }

            this.jumpSubTicks++;
            this.serpent.faceTargetSmoothly(target, 15.0F, 15.0F);

            if (this.jumpSubTicks == 17) {
                this.performBiteDamage(target, 1.25F, 1.35D);
            }
        }

        private void beginJumpBiteLaunch() {
            this.jumpSubTicks = 0;
            this.serpent.setAttackState(ATTACK_JUMP_BITE);
            this.serpent.triggerAnim("attack_controller", "attack1");
            this.serpent.jumpBiteCooldown = 80 + this.serpent.getRandom().nextInt(50);

            LivingEntity target = this.serpent.getTarget();
            if (target != null) {
                this.serpent.faceTargetSmoothly(target, 60.0F, 40.0F);
                double dx = target.getX() - this.serpent.getX();
                double dz = target.getZ() - this.serpent.getZ();
                double horiz = Math.sqrt(dx * dx + dz * dz);
                double speed = horiz > 0.1D ? Mth.clamp(horiz / 13.0D, 0.55D, 1.35D) : 0.0D;
                double dy = target.getY() - this.serpent.getY();
                double vy = Mth.clamp(0.65D + dy * 0.08D, 0.58D, 1.08D);

                if (horiz > 0.1D) {
                    this.serpent.setDeltaMovement((dx / horiz) * speed, vy, (dz / horiz) * speed);
                } else {
                    this.serpent.setDeltaMovement(0.0D, vy, 0.0D);
                }
            }

            this.serpent.setNoGravity(false);
            this.serpent.level().playSound(
                    null,
                    this.serpent.blockPosition(),
                    this.serpent.isInFluid() ? SoundEvents.GENERIC_SPLASH : SoundEvents.RAVAGER_STEP,
                    SoundSource.HOSTILE,
                    1.6F,
                    0.75F
            );
        }
    }

    /**
     * 攻撃クールダウン中の追尾＋距離を取る制御
     */
    private static class SerpentMeleeChaseGoal extends MeleeAttackGoal {
        private final VolcanicSerpentEntity serpent;
        private Vec3 landRetreatPos;
        private int retreatRepathTicks;

        private SerpentMeleeChaseGoal(VolcanicSerpentEntity serpent, double speedModifier, boolean followIfNotSeen) {
            super(serpent, speedModifier, followIfNotSeen);
            this.serpent = serpent;
        }

        @Override
        protected void checkAndPerformAttack(LivingEntity enemy, double distToEnemySqr) {
            // バニラの無モーション即時攻撃を無効化し、すべて5種の専用攻撃へ任せる
        }

        @Override
        public void start() {
            super.start();
            this.landRetreatPos = null;
            this.retreatRepathTicks = 0;
        }

        @Override
        public void tick() {
            LivingEntity target = this.serpent.getTarget();
            if (target == null) {
                super.tick();
                return;
            }

            // 突進やジャンプ噛みつきのためにターゲットから距離を取る
            if (this.serpent.retreatTicks > 0) {
                double distSqr = this.serpent.distanceToSqr(target);
                if (distSqr >= 121.0D || (this.serpent.horizontalCollision && this.serpent.retreatTicks < 20)) {
                    this.serpent.retreatTicks = 0;
                    this.serpent.getNavigation().stop();
                    return;
                }

                if (this.serpent.isInFluid()) {
                    Vec3 away = this.serpent.position().subtract(target.position());
                    double horiz = Math.sqrt(away.x * away.x + away.z * away.z);
                    double nx = horiz > 0.01D ? away.x / horiz : -Mth.sin(this.serpent.getYRot() * Mth.DEG_TO_RAD);
                    double nz = horiz > 0.01D ? away.z / horiz : Mth.cos(this.serpent.getYRot() * Mth.DEG_TO_RAD);
                    this.serpent.getMoveControl().setWantedPosition(
                            this.serpent.getX() + nx * 14.0D,
                            this.serpent.getY(),
                            this.serpent.getZ() + nz * 14.0D,
                            1.45D
                    );
                } else {
                    if (this.retreatRepathTicks-- <= 0 || this.landRetreatPos == null || this.serpent.getNavigation().isDone()) {
                        Vec3 awayPos = DefaultRandomPos.getPosAway(this.serpent, 16, 7, target.position());
                        if (awayPos != null) {
                            this.landRetreatPos = awayPos;
                            this.serpent.getNavigation().moveTo(awayPos.x, awayPos.y, awayPos.z, 1.3D);
                        } else {
                            // 後ろに障害物がある場合も直接反対側へ移動を試みる
                            Vec3 away = this.serpent.position().subtract(target.position());
                            double horiz = Math.max(0.01D, Math.sqrt(away.x * away.x + away.z * away.z));
                            this.serpent.getMoveControl().setWantedPosition(
                                    this.serpent.getX() + (away.x / horiz) * 12.0D,
                                    this.serpent.getY(),
                                    this.serpent.getZ() + (away.z / horiz) * 12.0D,
                                    1.25D
                            );
                        }
                        this.retreatRepathTicks = 12;
                    }
                }
                return;
            }

            super.tick();
            if (!this.serpent.isInFluid()) {
                return;
            }

            if (this.serpent.getNavigation().isDone() || this.serpent.getNavigation().getPath() == null) {
                this.serpent.getMoveControl().setWantedPosition(
                        target.getX(),
                        target.getY(),
                        target.getZ(),
                        1.25D
                );
            }
        }
    }

    /**
     * 液体内の3D遊泳（遠くまで真っすぐ進みつつ上下深度も変化させる）
     */
    private static class SwimWanderGoal extends Goal {
        private final VolcanicSerpentEntity serpent;
        private Vec3 directTarget;
        private int repathTicks;

        private SwimWanderGoal(VolcanicSerpentEntity serpent) {
            this.serpent = serpent;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return this.serpent.getTarget() == null && this.serpent.isInFluid();
        }

        @Override
        public boolean canContinueToUse() {
            return this.serpent.getTarget() == null && this.serpent.isInFluid();
        }

        @Override
        public void start() {
            this.repathTicks = 0;
            this.directTarget = null;
        }

        @Override
        public void stop() {
            this.directTarget = null;
        }

        @Override
        public void tick() {
            boolean needNewTarget = this.repathTicks-- <= 0
                    || (this.directTarget == null && this.serpent.getNavigation().isDone())
                    || (this.directTarget != null && this.serpent.position().distanceToSqr(this.directTarget) < 6.25D);

            if (needNewTarget) {
                Vec3 dest = this.findSwimDestination();
                if (dest != null) {
                    boolean pathStarted = this.serpent.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.0D);
                    this.directTarget = pathStarted ? null : dest;
                    this.repathTicks = 80 + this.serpent.getRandom().nextInt(60);
                } else {
                    this.directTarget = null;
                    this.repathTicks = 15;
                }
            } else if (this.directTarget != null) {
                this.serpent.getMoveControl().setWantedPosition(
                        this.directTarget.x,
                        this.directTarget.y,
                        this.directTarget.z,
                        1.0D
                );
            }
        }

        @Nullable
        private Vec3 findSwimDestination() {
            RandomSource random = this.serpent.getRandom();
            BlockPos origin = this.serpent.blockPosition();

            boolean nearSurface = !isSerpentFluid(this.serpent.level(), origin.above(2));
            boolean nearFloor = !isSerpentFluid(this.serpent.level(), origin.below(2));
            float baseYawRad = this.serpent.getYRot() * Mth.DEG_TO_RAD;

            for (int attempt = 0; attempt < 20; attempt++) {
                float angle = baseYawRad + (random.nextFloat() * 2.0F - 1.0F) * (110.0F * Mth.DEG_TO_RAD);
                double dist = 8.0D + random.nextDouble() * 16.0D;
                int dx = Mth.floor(-Mth.sin(angle) * dist);
                int dz = Mth.floor(Mth.cos(angle) * dist);
                int dy = random.nextInt(17) - 8;

                if (nearSurface && !nearFloor && dy > 0) {
                    dy = -dy;
                } else if (nearFloor && !nearSurface && dy < 0) {
                    dy = -dy;
                }

                BlockPos candidate = origin.offset(dx, dy, dz);
                if (isSerpentFluid(this.serpent.level(), candidate)
                        && !this.serpent.level().getBlockState(candidate.above()).blocksMotion()) {
                    return Vec3.atBottomCenterOf(candidate);
                }
            }

            return null;
        }
    }

    /**
     * 非戦闘時：液体表面まで上昇して空中へ飛び出す（ボーンサーペントのJump参考）
     */
    private static class FluidBreachJumpGoal extends Goal {
        private final VolcanicSerpentEntity serpent;
        private double surfaceY;
        private double jumpTargetX;
        private double jumpTargetZ;
        private int ascendTicks;
        private boolean launched;

        private FluidBreachJumpGoal(VolcanicSerpentEntity serpent) {
            this.serpent = serpent;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (this.serpent.getTarget() != null
                    || this.serpent.breachCooldown > 0
                    || !this.serpent.isInFluid()
                    || this.serpent.getRandom().nextInt(100) != 0) {
                return false;
            }

            BlockPos pos = this.serpent.blockPosition();
            for (int up = 1; up <= 8; up++) {
                BlockPos check = pos.above(up);
                if (!isSerpentFluid(this.serpent.level(), check)) {
                    boolean openAir = this.serpent.level().isEmptyBlock(check)
                            && this.serpent.level().isEmptyBlock(check.above(1))
                            && this.serpent.level().isEmptyBlock(check.above(2));
                    if (openAir) {
                        this.surfaceY = check.getY();
                        float yawRad = this.serpent.getYRot() * Mth.DEG_TO_RAD;
                        this.jumpTargetX = this.serpent.getX() - Mth.sin(yawRad) * 6.0D;
                        this.jumpTargetZ = this.serpent.getZ() + Mth.cos(yawRad) * 6.0D;
                        return true;
                    }
                    return false;
                }
            }
            return false;
        }

        @Override
        public boolean canContinueToUse() {
            return !this.launched
                    && this.serpent.getTarget() == null
                    && this.serpent.isInFluid()
                    && this.ascendTicks < 50;
        }

        @Override
        public void start() {
            this.ascendTicks = 0;
            this.launched = false;
            this.serpent.getNavigation().stop();
        }

        @Override
        public void tick() {
            this.ascendTicks++;
            this.serpent.getMoveControl().setWantedPosition(
                    this.jumpTargetX,
                    this.surfaceY + 1.5D,
                    this.jumpTargetZ,
                    1.4D
            );

            if (this.serpent.getY() >= this.surfaceY - 1.4D) {
                Vec3 forward = Vec3.directionFromRotation(0.0F, this.serpent.getYRot()).scale(0.55D);
                this.serpent.setDeltaMovement(forward.x, 0.92D, forward.z);
                this.launched = true;
                this.serpent.breachCooldown = 180 + this.serpent.getRandom().nextInt(160);
            }
        }
    }

    /**
     * 陸に上がった際、近くのマグマや水を探して中まで入る
     */
    private static class FindFluidGoal extends Goal {
        private final VolcanicSerpentEntity serpent;
        private BlockPos targetFluidPos;
        private int searchCooldown;
        private int stuckTicks;
        private double lastDistSqr;

        private FindFluidGoal(VolcanicSerpentEntity serpent) {
            this.serpent = serpent;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (this.serpent.isInFluid() || this.serpent.getTarget() != null) {
                return false;
            }
            if (this.searchCooldown > 0) {
                this.searchCooldown--;
                return false;
            }
            this.targetFluidPos = this.findNearestFluid();
            this.searchCooldown = 20;
            return this.targetFluidPos != null;
        }

        @Override
        public boolean canContinueToUse() {
            return !this.serpent.isInFluid()
                    && this.serpent.getTarget() == null
                    && this.targetFluidPos != null
                    && isSerpentFluid(this.serpent.level(), this.targetFluidPos)
                    && this.stuckTicks < 80;
        }

        @Override
        public void start() {
            this.stuckTicks = 0;
            this.lastDistSqr = Double.MAX_VALUE;
            if (this.targetFluidPos != null) {
                this.serpent.getNavigation().moveTo(
                        this.targetFluidPos.getX() + 0.5D,
                        this.targetFluidPos.getY() + 0.5D,
                        this.targetFluidPos.getZ() + 0.5D,
                        1.05D
                );
            }
        }

        @Override
        public void stop() {
            if (this.stuckTicks >= 80) {
                this.searchCooldown = 100;
            }
            this.targetFluidPos = null;
            this.serpent.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (this.targetFluidPos == null) {
                return;
            }

            double tx = this.targetFluidPos.getX() + 0.5D;
            double ty = this.targetFluidPos.getY() + 0.5D;
            double tz = this.targetFluidPos.getZ() + 0.5D;
            double distSqr = this.serpent.distanceToSqr(tx, ty, tz);

            if (distSqr <= 25.0D || this.serpent.getNavigation().isDone()) {
                this.serpent.getMoveControl().setWantedPosition(tx, ty, tz, 1.15D);
                if (this.serpent.horizontalCollision && this.serpent.onGround()) {
                    this.serpent.getJumpControl().jump();
                }
            }

            if (this.serpent.tickCount % 20 == 0) {
                if (distSqr > this.lastDistSqr - 1.0D) {
                    this.stuckTicks += 20;
                } else {
                    this.stuckTicks = 0;
                    this.lastDistSqr = distSqr;
                }
            }
        }

        @Nullable
        private BlockPos findNearestFluid() {
            BlockPos origin = this.serpent.blockPosition();
            BlockPos closest = null;
            double bestDistSqr = Double.MAX_VALUE;

            for (int dx = -24; dx <= 24; dx += 2) {
                for (int dz = -24; dz <= 24; dz += 2) {
                    for (int dy = -10; dy <= 6; dy += 2) {
                        BlockPos pos = origin.offset(dx, dy, dz);
                        if (isSerpentFluid(this.serpent.level(), pos)
                                && !this.serpent.level().getBlockState(pos.above()).blocksMotion()) {
                            double distSqr = pos.distSqr(origin);
                            if (distSqr < bestDistSqr) {
                                bestDistSqr = distSqr;
                                closest = pos;
                            }
                        }
                    }
                }
            }
            return closest;
        }
    }

    /**
     * 地上用ランダム徘徊（近くに液体がない場合でも動き回る）
     */
    private static class LandWanderGoal extends Goal {
        private final VolcanicSerpentEntity serpent;
        private double targetX;
        private double targetY;
        private double targetZ;
        private int moveTicks;

        private LandWanderGoal(VolcanicSerpentEntity serpent) {
            this.serpent = serpent;
            this.setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (this.serpent.isInFluid()
                    || this.serpent.getTarget() != null
                    || this.serpent.getRandom().nextInt(30) != 0) {
                return false;
            }

            Vec3 pos = DefaultRandomPos.getPos(this.serpent, 16, 7);
            if (pos == null) {
                pos = LandRandomPos.getPos(this.serpent, 16, 7);
            }
            if (pos == null) {
                return false;
            }

            this.targetX = pos.x;
            this.targetY = pos.y;
            this.targetZ = pos.z;
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return !this.serpent.isInFluid()
                    && this.serpent.getTarget() == null
                    && !this.serpent.getNavigation().isDone()
                    && this.moveTicks > 0;
        }

        @Override
        public void start() {
            this.moveTicks = 120;
            this.serpent.getNavigation().moveTo(this.targetX, this.targetY, this.targetZ, 0.85D);
        }

        @Override
        public void tick() {
            this.moveTicks--;
        }

        @Override
        public void stop() {
            this.serpent.getNavigation().stop();
        }
    }
}