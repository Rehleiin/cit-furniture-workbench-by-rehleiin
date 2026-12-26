package de.rehleiin.furniture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A piece that stands or hangs somewhere. It is no block, so it can be anywhere, even in or on another piece. */
public class PieceEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> DATA_ITEM =
            SynchedEntityData.defineId(PieceEntity.class, EntityDataSerializers.ITEM_STACK);
    /** How much further forward a piece counts than a block in the same place. */
    public static final float IN_FRONT = 0.01F;
    private static final EntityDataAccessor<Integer> DATA_TURN =
            SynchedEntityData.defineId(PieceEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_POSE =
            SynchedEntityData.defineId(PieceEntity.class, EntityDataSerializers.INT);
    private static final Spot.Pose[] POSES = Spot.Pose.values();
    /** Things of these mods can be put onto furniture like onto a block. */
    private static final String ALBUM_MOD = "realcamera_album";
    private static final String CAMERA_MOD = "realcamera";

    public PieceEntity(EntityType<? extends PieceEntity> type, Level level) {
        super(type, level);
    }

    public PieceEntity(Level level, ItemStack stack, Spot spot) {
        this(CozyFurniture.PIECE_ENTITY, level);
        entityData.set(DATA_ITEM, stack);
        entityData.set(DATA_TURN, spot.turn());
        entityData.set(DATA_POSE, spot.pose().ordinal());
        setPos(spot.at());
    }

    public ItemStack getItem() {
        return entityData.get(DATA_ITEM);
    }

    public @Nullable Piece piece() {
        return Piece.of(getItem());
    }

    public Spot spot() {
        return new Spot(position(), entityData.get(DATA_TURN), POSES[Math.floorMod(entityData.get(DATA_POSE), POSES.length)]);
    }

    /** Called after it was put somewhere. */
    void lightUp() {
        Piece piece = piece();
        BlockPos pos = lightPos();
        if (piece != null && piece.light() > 0 && level().getBlockState(pos).isAir()) {
            level().setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, piece.light()), Block.UPDATE_ALL);
        }
    }

    private BlockPos lightPos() {
        return BlockPos.containing(getBoundingBox().getCenter());
    }

    private boolean isLamp() {
        Piece piece = piece();
        return piece != null && piece.light() > 0;
    }

    private void lightDown() {
        BlockPos pos = lightPos();
        if (isLamp() && level().getBlockState(pos).is(Blocks.LIGHT) && level().getEntitiesOfClass(PieceEntity.class,
                new AABB(pos), other -> other != this && other.isLamp() && other.lightPos().equals(pos)).isEmpty()) {
            level().removeBlock(pos, false);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ITEM, ItemStack.EMPTY);
        builder.define(DATA_TURN, 0);
        builder.define(DATA_POSE, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (DATA_ITEM.equals(accessor) || DATA_TURN.equals(accessor) || DATA_POSE.equals(accessor)) {
            setBoundingBox(makeBoundingBox());
        }
    }

    @Override
    protected AABB makeBoundingBox(Vec3 at) {
        Piece piece = piece();
        Spot spot = spot();
        return piece == null ? super.makeBoundingBox(at) : new Spot(at, spot.turn(), spot.pose()).box(piece);
    }

    @Override
    public void tick() {
        // Furniture just stands there.
    }

    @Override
    public boolean canBeCollidedWith(@Nullable Entity other) {
        Piece piece = piece();
        return piece != null && piece.solid() && spot().pose() == Spot.Pose.STANDING;
    }

    @Override
    public Vec3 getLightProbePosition(float partialTicks) {
        Vec3 center = getBoundingBox().getCenter();
        if (!level().getBlockState(BlockPos.containing(center)).canOcclude()) {
            return center;
        }
        // It is dark inside of a block, so a cabinet around a furnace takes the light from beside it.
        AABB box = getBoundingBox().inflate(0.1);
        Vec3 best = center;
        int brightest = -1;
        for (Vec3 side : new Vec3[] {new Vec3(center.x, box.maxY, center.z), new Vec3(center.x, center.y, box.minZ),
                new Vec3(center.x, center.y, box.maxZ), new Vec3(box.minX, center.y, center.z), new Vec3(box.maxX, center.y, center.z)}) {
            int light = level().getMaxLocalRawBrightness(BlockPos.containing(side));
            if (light > brightest) {
                brightest = light;
                best = side;
            }
        }
        return best;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
        if (player.isSpectator() || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (isFromCameraMods(held)) {
            Vec3 hit = position().add(at);
            return held.useOn(new UseOnContext(player, hand, new BlockHitResult(hit, Direction.UP,
                    BlockPos.containing(hit.x, hit.y - 0.01, hit.z), false)));
        }
        // Everything else is up to the client, see UsePayload.
        return InteractionResult.PASS;
    }

    void turn(Player player, int steps) {
        if (player.mayBuild() && spot().pose() == Spot.Pose.STANDING) {
            entityData.set(DATA_TURN, spot().turned(steps).turn());
            playSound(SoundEvents.ITEM_FRAME_ROTATE_ITEM, 1.0F, 1.0F);
        }
    }

    /** Moves it by whole pixels. */
    void nudge(int x, int y, int z) {
        lightDown();
        setPos(position().add(x / 16.0, y / 16.0, z / 16.0));
        lightUp();
        needsSync = true;
    }

    /** Whether it is something like an album, which can be put onto furniture. */
    public static boolean isFromCameraMods(ItemStack stack) {
        String mod = BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace();
        return mod.equals(ALBUM_MOD) || mod.equals(CAMERA_MOD);
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        return attacker instanceof Player player && !player.mayBuild();
    }

    /** Only players take furniture down, no creeper and no fire ruins a room. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (isRemoved() || !(source.getEntity() instanceof Player player) || source.getDirectEntity() != player) {
            return false;
        }
        playSound(SoundEvents.WOOD_BREAK, 1.0F, 1.0F);
        lightDown();
        if (!player.hasInfiniteMaterials() && level.getGameRules().get(GameRules.ENTITY_DROPS)) {
            spawnAtLocation(level, getItem().copy());
        }
        discard();
        return true;
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE_ENTITY;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    /** So that a cabinet is in front of the block it fits around, even if both are equally large. */
    @Override
    public float getPickRadius() {
        return IN_FRONT;
    }

    @Override
    public ItemStack getPickResult() {
        return getItem().copy();
    }

    @Override
    protected Component getTypeName() {
        return getItem().isEmpty() ? super.getTypeName() : getItem().getHoverName();
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        if (!getItem().isEmpty()) {
            output.store("Item", ItemStack.CODEC, getItem());
        }
        output.putInt("Turn", entityData.get(DATA_TURN));
        output.putInt("Pose", entityData.get(DATA_POSE));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        entityData.set(DATA_ITEM, input.read("Item", ItemStack.CODEC).orElse(ItemStack.EMPTY));
        entityData.set(DATA_TURN, Math.floorMod(input.getIntOr("Turn", 0), Spot.TURNS));
        entityData.set(DATA_POSE, Math.floorMod(input.getIntOr("Pose", 0), POSES.length));
    }
}
