package dev.nookworks.punchingbag;

import dev.nookworks.port.core.EntityClicks;
import java.util.List;
import java.util.UUID;

import dev.nookworks.block.Clicks;
import dev.nookworks.cooking.TrayBlock;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.CombatTracker;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.material.PushReaction;
import dev.nookworks.port.storage.ValueInput;
import dev.nookworks.port.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.fluids.FluidType;
import org.jspecify.annotations.Nullable;
import net.minecraft.nbt.CompoundTag;
import dev.nookworks.port.storage.ValueIO;

/**
 * A punching bag to try weapons on (the user, 2026-12-25: 「サンドバッグも入れていい」), standing on its foot or hung on a
 * chain. It takes every blow as a mob would - what it wears on its head and chest counts, and does not wear out - and
 * never breaks: it rocks, and the damage is written in the air beside it ({@link Blows}). Mobs pass it by, nothing but a
 * piston moves it, and no potion stays on it. A sneaking empty hand takes it down, by either button, with what it wears.
 */
public class PunchingBagEntity extends LivingEntity implements EntityClicks.AtAPoint {
    private static final EntityDataAccessor<Integer> LEATHER = SynchedEntityData.defineId(PunchingBagEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> HANGING = SynchedEntityData.defineId(PunchingBagEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Blows> BLOWS = SynchedEntityData.defineId(PunchingBagEntity.class, Blows.ENTITY_SERIALIZER);

    /** What it can wear. */
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST};
    /** Its head begins here, in blocks from its foot: a click above it is on what it wears there, and so its eyes are. */
    public static final float NECK = 1.45F;
    /** How far up a ceiling is looked for, from its top: past the longest chain it is hung on. */
    private static final double REACH = 4.0;
    /** A client's: after this many ticks not ticked (hidden, with a mod that culls), what it was told meanwhile is let be. */
    private static final long AWAY = 10;

    /** What it wears, by {@link EquipmentSlot#getIndex}. PORT: 1.21.1 leaves that to each kind of entity (26.3 keeps it for all). */
    private final NonNullList<ItemStack> armour = NonNullList.withSize(4, ItemStack.EMPTY);

    // the server's
    private long weakPointAt = -1;
    private long criticalAt = -1;
    private @Nullable UUID criticalBy;
    /** What the last blow did, as loud as it is heard. */
    private float dealt;
    /** When the telling now under way was begun. */
    private long tellingAt;
    /** What it was last seen to wear, and that as it was put on: {@link #keepWorn}. */
    private final ItemStack[] worn = {ItemStack.EMPTY, ItemStack.EMPTY};
    private final ItemStack[] whole = {ItemStack.EMPTY, ItemStack.EMPTY};
    /**
     * Nothing is written down of what struck it: nobody asks how it died. The game forgets a mob's blows once it has been
     * let be for five seconds, which one before a dispenser never is, and kept every arrow with them.
     */
    private final CombatTracker nothing = new CombatTracker(this) {
        @Override
        public void recordDamage(DamageSource source, float damage) {}
    };

    // a client's
    private final BagSwing swing = new BagSwing();
    private final BagNumbers numbers = new BagNumbers();
    private int seen;
    private int seenBlows;
    private long tickedAt;
    private float chain = 0.5F;

    public PunchingBagEntity(EntityType<? extends PunchingBagEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createLivingAttributes().add(Attributes.STEP_HEIGHT, 0.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(LEATHER, 0);
        data.define(HANGING, false);
        data.define(BLOWS, Blows.NONE);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag portTag) {
        ValueOutput output = ValueIO.output(this, portTag, this.registryAccess()); // PORT: 1.21.1 hands a tag
        super.addAdditionalSaveData(portTag);
        output.store("leather", BagLeather.CODEC, this.leather());
        output.putBoolean("hanging", this.hanging());
        CompoundTag equipment = new CompoundTag(); // under the name and laid out as 26.3 keeps every mob's
        for (EquipmentSlot slot : WORN) {
            ItemStack stack = this.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                equipment.put(slot.getName(), stack.save(this.registryAccess()));
            }
        }
        if (!equipment.isEmpty()) {
            portTag.put("equipment", equipment);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag portTag) {
        ValueInput input = ValueIO.input(this, portTag, this.registryAccess()); // PORT: 1.21.1 hands a tag
        super.readAdditionalSaveData(portTag);
        this.setLeather(input.read("leather", BagLeather.CODEC).orElse(BagLeather.BLACK));
        this.setHanging(input.getBooleanOr("hanging", false));
        CompoundTag equipment = portTag.getCompound("equipment");
        for (EquipmentSlot slot : WORN) {
            this.armour.set(slot.getIndex(), ItemStack.parseOptional(this.registryAccess(), equipment.getCompound(slot.getName())));
        }
        this.setHealth(this.getMaxHealth());
    }

    public BagLeather leather() {
        return BagLeather.byId(this.entityData.get(LEATHER));
    }

    public void setLeather(BagLeather leather) {
        this.entityData.set(LEATHER, leather.ordinal());
    }

    /** Whether it hangs on a chain, rather than standing on its foot. */
    public boolean hanging() {
        return this.entityData.get(HANGING);
    }

    void setHanging(boolean hanging) {
        this.entityData.set(HANGING, hanging);
    }

    /** The blows it was last struck, as those who watch it are told. Public for tests. */
    public Blows blows() {
        return this.entityData.get(BLOWS);
    }

    /** The item it is taken down as: its leather, and its name if it has one. What it wears is not in it. */
    public ItemStack asItem() {
        ItemStack stack = PunchingBagItem.of(this.leather());
        stack.set(DataComponents.CUSTOM_NAME, this.getCustomName());
        return stack;
    }

    @Override
    public ItemStack getPickResult() {
        return this.asItem();
    }

    // ---- being struck

    /**
     * For add-ons: the blow about to be dealt to {@code struck} lands where it hurts most - a gun's shot to the head - so
     * that a Punching Bag writes it in that colour. Call it on the server right before the damage; anything but a
     * Punching Bag pays it no heed.
     */
    public static void weakPoint(Entity struck) {
        if (struck instanceof PunchingBagEntity bag) {
            bag.weakPointAt = bag.level().getGameTime();
        }
    }

    /** {@code player}'s swing, its damage about to be dealt, is a critical one. */
    void expectCritical(Player player) {
        this.criticalAt = this.level().getGameTime();
        this.criticalBy = player.getUUID();
    }

    @Override
    public boolean hurt(DamageSource source, float damage) {
        if (!(this.level() instanceof ServerLevel level)) {
            return super.hurt(source, damage); // PORT: 26.3's client side is the parent's hurtClient
        }
        if (this.isRemoved()) {
            return false;
        }
        boolean someones = source.getEntity() != null || source.getDirectEntity() != null;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !someones) { // /kill, and the void
            this.kill();
            return false;
        }
        if (someones) {
            // each blow counts whole, a burst's every round: only fire, cactus and the like keep the game's own pace
            this.invulnerableTime = 0;
        }
        return super.hurt(source, damage);
    }

    @Override
    protected void actuallyHurt(DamageSource source, float damage) {
        super.actuallyHurt(source, damage);
        float done = this.damageContainers.isEmpty() ? damage : this.damageContainers.peek().getNewDamage();
        this.dealt = done > 0.0F ? Math.min(done, Float.MAX_VALUE) : 0.0F; // no number at all, from another mod's sum: 0
        Blows.Blow blow = new Blows.Blow(this.kindOf(source), this.dealt, this.wayOf(source));
        Blows told = this.blows();
        long now = this.level().getGameTime();
        // sent as the next tick begins: more before that goes with them, and so where it cannot be told whether they are sent
        // (something else of it is not: arrows that stick in it by the dozen fall out one a tick). A client knows how many of
        // a telling it has seen
        if (told.number() > 0 && (now == this.tellingAt || now == this.tellingAt + 1 && this.entityData.isDirty())) {
            this.entityData.set(BLOWS, told.and(blow));
        } else {
            this.tellingAt = now;
            this.entityData.set(BLOWS, told.next(blow));
        }
    }

    @Override
    public CombatTracker getCombatTracker() {
        return this.nothing;
    }

    private Blows.Kind kindOf(DamageSource source) {
        long now = this.level().getGameTime();
        if (this.weakPointAt == now) {
            this.weakPointAt = -1;
            return Blows.Kind.WEAK_POINT;
        }
        if (this.criticalAt == now && source.getDirectEntity() instanceof Player player && player.getUUID().equals(this.criticalBy)) {
            this.criticalAt = -1;
            return Blows.Kind.CRITICAL;
        }
        if (source.is(DamageTypeTags.IS_LIGHTNING)) {
            return Blows.Kind.LIGHTNING;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            return Blows.Kind.BLAST;
        }
        if (source.is(DamageTypeTags.IS_FIRE)) {
            return Blows.Kind.FIRE;
        }
        if (source.is(DamageTypeTags.IS_FREEZING)) {
            return Blows.Kind.COLD;
        }
        if (source.is(Tags.DamageTypes.IS_MAGIC) || source.is(Tags.DamageTypes.IS_POISON) || source.is(Tags.DamageTypes.IS_WITHER)) {
            return Blows.Kind.MAGIC;
        }
        return source.getEntity() instanceof LivingEntity ? Blows.Kind.PLAIN : Blows.Kind.OTHER; // an anvil's is the anvil
    }

    /** The way it is pushed: on the way a shot was flying, else away from where it came from - and any way where that is nowhere. */
    private float wayOf(DamageSource source) {
        Vec3 way = Vec3.ZERO;
        if (source.getDirectEntity() instanceof Projectile shot) {
            way = shot.getDeltaMovement();
        }
        Vec3 from = source.getSourcePosition();
        if (way.horizontalDistanceSqr() < 1.0E-4 && from != null) {
            way = this.position().subtract(from);
        }
        return way.horizontalDistanceSqr() < 1.0E-4 ? this.random.nextFloat() * Mth.TWO_PI : (float) Math.atan2(way.z, way.x);
    }

    /** Whole, whatever it takes. */
    @Override
    public void setHealth(float health) {
        super.setHealth(this.getMaxHealth());
    }

    /** By a command, or in the void: gone, as an armour stand is. */
    @Override
    public void kill() {
        this.remove(RemovalReason.KILLED);
        this.gameEvent(GameEvent.ENTITY_DIE);
    }

    /** The harder the blow, the louder and the deeper. */
    @Override
    protected void playHurtSound(DamageSource source) {
        float hard = Math.min(1.0F, this.dealt / 20.0F);
        this.playSound(ModSounds.PUNCHING_BAG_HIT.get(), 0.5F + 0.5F * hard, 1.15F - 0.35F * hard + (this.random.nextFloat() - 0.5F) * 0.1F);
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.PUNCHING_BAG_HIT.get();
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return null;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.BLOCKS;
    }

    // ---- let be by mobs, potions, water and the like

    @Override
    public boolean attackable() {
        return false;
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return false;
    }

    /** Every mob's friend. (PORT: 1.21.1's Warden, which goes for whatever it hears, asks only its own side: WardenMixin.) */
    @Override
    public boolean isAlliedTo(Entity other) {
        return other instanceof Mob || super.isAlliedTo(other);
    }

    /** A potion of harming does its damage; nothing that lasts stays on it. */
    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return effect.getEffect().value().isInstantenous();
    }

    /** PORT: 26.3's {@code canBreatheUnderwater}, which 1.21.1 answers from a tag alone. */
    @Override
    public boolean canDrownInFluidType(FluidType type) {
        return false;
    }

    @Override
    public boolean isInWall() {
        return false;
    }

    @Override
    public boolean canFreeze() {
        return false;
    }

    @Override
    public boolean causeFallDamage(float distance, float modifier, DamageSource source) {
        return false;
    }

    // ---- staying where it was put

    @Override
    public boolean isNoGravity() {
        return this.hanging() || super.isNoGravity();
    }

    @Override
    public void travel(Vec3 input) {
        if (!this.hanging()) {
            super.travel(Vec3.ZERO);
        }
    }

    /** Down to the ground, and as a piston pushes: nothing else moves it, a belt or a fishing rod. */
    @Override
    public void move(MoverType type, Vec3 delta) {
        if (this.hanging()) {
            return;
        }
        if (type == MoverType.PISTON || type == MoverType.SHULKER_BOX) {
            super.move(type, delta);
        } else if (delta.y < 0.0) {
            super.move(type, new Vec3(0.0, delta.y, 0.0));
        }
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return this.hanging() ? PushReaction.IGNORE : super.getPistonPushReaction();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {}

    @Override
    protected void pushEntities() {}

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean ignorePassenger) {
        return false;
    }

    /** It faces the way it was set, as an armour stand does. */
    @Override
    protected float tickHeadTurn(float yaw, float walked) {
        this.yBodyRotO = this.yRotO;
        this.yBodyRot = this.getYRot();
        return 0.0F;
    }

    @Override
    public void setYBodyRot(float yaw) {
        this.yBodyRotO = this.yRotO = yaw;
        this.yHeadRotO = this.yHeadRot = yaw;
        this.yBodyRot = yaw;
    }

    @Override
    public void setYHeadRot(float yaw) {
        this.yBodyRotO = this.yRotO = yaw;
        this.yHeadRotO = this.yHeadRot = yaw;
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    // ---- set up, worked and taken down by hand

    /** Whether {@code player} may work it, as they might a block there: taken down, dyed, dressed. Anyone may strike it. */
    private boolean mayWork(Player player) {
        return player.mayBuild() && this.level().mayInteract(player, this.blockPosition());
    }

    /** Sneaking, an empty hand takes it down; every other swing is a blow. */
    @Override
    public boolean skipAttackInteraction(Entity source) {
        if (!(source instanceof Player player) || !player.isSecondaryUseActive() || !player.getMainHandItem().isEmpty() || !this.mayWork(player)) {
            return false;
        }
        if (this.level() instanceof ServerLevel) {
            this.takeDown(player);
        }
        return true;
    }

    @Override
    public InteractionResult interactAt(Player player, Vec3 location, InteractionHand hand) {
        boolean heldOn = HeldClick.repeats(player); // asked whatever is in hand: the press that set it up goes on over it
        ItemStack held = player.getItemInHand(hand);
        Runnable work = this.workOf(player, hand, held, location);
        if (work == null) {
            return InteractionResult.PASS; // what is in hand is used as if nothing were there: a name tag on it, a bow drawn at it
        }
        if (!this.mayWork(player)) {
            return InteractionResult.FAIL;
        }
        if (!this.level().isClientSide()) {
            this.keepWorn(); // as it was put on, should Thorns have worn it out this very tick
            if (heldOn || held.isEmpty() && HeldClick.emptied(player)) {
                return Clicks.REFUSED; // the button held on: from hanging it up, or from the last thing done to it
            }
            work.run();
            HeldClick.mark(player);
        }
        return InteractionResult.SUCCESS;
    }

    /** What a click with {@code held} does to it, or null for nothing. */
    private @Nullable Runnable workOf(Player player, InteractionHand hand, ItemStack held, Vec3 location) {
        if (held.isEmpty()) {
            if (hand != InteractionHand.MAIN_HAND) {
                return null;
            }
            if (player.isSecondaryUseActive()) {
                return () -> this.takeDown(player);
            }
            EquipmentSlot slot = this.wornAt(location.y);
            ItemStack worn = this.getItemBySlot(slot);
            return worn.isEmpty() ? null : () -> {
                this.setItemSlot(slot, ItemStack.EMPTY);
                player.setItemInHand(hand, worn);
            };
        }
        BagLeather dyed = BagLeather.dyedBy(held);
        if (dyed != null) {
            return dyed == this.leather() ? null : () -> {
                this.setLeather(dyed);
                this.playSound(SoundEvents.DYE_USE, 1.0F, 1.0F);
                held.consume(1, player);
            };
        }
        EquipmentSlot slot = this.getEquipmentSlotForItem(held);
        return !this.canUseSlot(slot) || !held.canEquip(slot, this) ? null : () -> {
            ItemStack worn = this.getItemBySlot(slot);
            this.setItemSlot(slot, held.consumeAndReturn(1, player));
            if (worn.isEmpty()) {
                return;
            }
            if (player.getItemInHand(hand).isEmpty()) {
                player.setItemInHand(hand, worn);
            } else {
                give(player, worn);
            }
        };
    }

    /** What a click {@code y} blocks up is on: its head or its chest - the other one where nothing is worn there. */
    private EquipmentSlot wornAt(double y) {
        EquipmentSlot at = y >= NECK ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
        return !this.getItemBySlot(at).isEmpty() ? at : at == EquipmentSlot.HEAD ? EquipmentSlot.CHEST : EquipmentSlot.HEAD;
    }

    @Override
    public boolean canUseSlot(EquipmentSlot slot) {
        return slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST;
    }

    /** With what it wears into {@code player}'s inventory: off the hand, so that the next click does not set it up again. */
    private void takeDown(Player player) {
        if (this.isRemoved()) {
            return;
        }
        this.keepWorn();
        if (!player.hasInfiniteMaterials()) {
            give(player, this.asItem());
        }
        for (EquipmentSlot slot : WORN) {
            ItemStack worn = this.getItemBySlot(slot);
            if (!worn.isEmpty()) {
                this.putOn(slot, ItemStack.EMPTY);
                give(player, worn);
            }
        }
        TrayBlock.keepHandEmpty(player.getInventory());
        this.playSound(ModSounds.PUNCHING_BAG_TAKE_DOWN.get(), 1.0F, 1.0F);
        this.gameEvent(GameEvent.ENTITY_DIE, player);
        this.discard();
    }

    /** Into their inventory, or down at their feet where that is full - in creative too, where the game has it vanish. */
    private static void give(Player player, ItemStack stack) {
        boolean room = !player.hasInfiniteMaterials() || player.getInventory().getFreeSlot() >= 0;
        if (!room || !player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
    }

    /** What it hung from is gone: it falls as an item, with what it wears - or, with entity drops off, is gone. */
    private void comeOff(ServerLevel level) {
        this.playSound(ModSounds.PUNCHING_BAG_TAKE_DOWN.get(), 1.0F, 0.9F);
        if (level.getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
            this.keepWorn();
            this.spawnAtLocation(this.asItem());
            for (EquipmentSlot slot : WORN) {
                this.spawnAtLocation(this.getItemBySlot(slot).copyAndClear());
            }
        }
        this.discard();
    }

    // ---- each tick

    /** From its top up to what it hangs from, or less than nothing where that is gone. */
    private double ceiling() {
        Vec3 top = this.position().add(0.0, this.getBbHeight(), 0.0);
        // as it was looked for when it was hung: a scaffold is there for whoever stands on it, not for what is under it
        BlockHitResult hit = this.level().clip(new ClipContext(top, top.add(0.0, REACH, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? -1.0 : hit.getLocation().y - top.y;
    }

    @Override
    public void tick() {
        this.keepWorn(); // before the game looks at what it wears, to which nothing has happened
        super.tick();
        if (this.isRemoved()) {
            return;
        }
        if (!(this.level() instanceof ServerLevel level)) {
            this.tickSeen();
        } else if (this.hanging() && this.tickCount % 10 == 5 && this.ceiling() < 0.0) {
            this.comeOff(level);
        }
    }

    /**
     * What it wears does not wear out. The game wears a mob's armour by Thorns alone, and in the end that breaks it: here it
     * is as it was put on again, at the latest by the next tick, and at once where it broke.
     */
    private void keepWorn() {
        if (this.level().isClientSide()) {
            return;
        }
        for (int i = 0; i < WORN.length; i++) {
            ItemStack now = this.getItemBySlot(WORN[i]);
            if (now != this.worn[i] || now.getDamageValue() < this.whole[i].getDamageValue() && !now.isEmpty()) {
                this.worn[i] = now;
                this.whole[i] = now.copy();
            } else if (now.isEmpty() && !this.whole[i].isEmpty()) {
                this.worn[i] = this.whole[i].copy();
                this.putOn(WORN[i], this.worn[i]);
            } else if (now.getDamageValue() > this.whole[i].getDamageValue()) {
                now.setDamageValue(this.whole[i].getDamageValue());
            }
        }
    }

    /** Not heard to break, nor its points taken off: it is back before the next blow. */
    @Override
    public void onEquippedItemBroken(Item broken, EquipmentSlot slot) {
        this.keepWorn();
    }

    /** Nothing but its head and its chest: what is put elsewhere, by a command, is not kept. */
    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        this.verifyEquippedItem(stack);
        if (this.canUseSlot(slot)) {
            this.onEquipItem(slot, this.getItemBySlot(slot), stack);
            this.putOn(slot, stack);
        }
    }

    /** As {@link #setItemSlot}, unheard. */
    private void putOn(EquipmentSlot slot, ItemStack stack) {
        this.armour.set(slot.getIndex(), stack);
        this.keepWorn(); // seen as it is put on, whoever does: Thorns might break it this very tick
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return this.canUseSlot(slot) ? this.armour.get(slot.getIndex()) : ItemStack.EMPTY;
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return this.armour;
    }

    // ---- what a client shows of it

    public BagSwing swing() {
        return this.swing;
    }

    public BagNumbers numbers() {
        return this.numbers;
    }

    /** From its top up to the ceiling, in blocks, while it hangs. */
    public float chain() {
        return this.chain;
    }

    private void tickSeen() {
        this.tickedAt = this.level().getGameTime();
        boolean hanging = this.hanging();
        if (hanging && this.tickCount % 10 == 1) {
            double up = this.ceiling();
            this.chain = up < 0.0 ? this.chain : (float) up;
        }
        for (LivingEntity near : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox(), e -> e != this && !e.isSpectator())) {
            this.swing.shove(near.getX() - near.xo, near.getZ() - near.zo, hanging);
        }
        this.swing.tick(hanging);
        this.numbers.tick();
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BLOWS.equals(key) && this.level().isClientSide()) {
            this.see(this.blows());
        }
    }

    private void see(Blows told) {
        List<Blows.Blow> news = told.since(this.seen, this.seenBlows);
        this.seen = told.number();
        this.seenBlows = told.blows().size();
        if (this.tickCount < 1 || this.level().getGameTime() - this.tickedAt > AWAY) {
            return; // struck before it came into sight, or while it was not looked at
        }
        float x = 0.0F;
        float z = 0.0F;
        float all = 0.0F;
        float way = 0.0F;
        for (Blows.Blow blow : news) {
            if (blow.damage() > 0.0F) {
                this.numbers.add(blow.kind(), blow.damage());
            }
            x += Mth.cos(blow.way()) * blow.damage();
            z += Mth.sin(blow.way()) * blow.damage();
            all += blow.damage();
            way = blow.way();
        }
        if (!news.isEmpty()) {
            // struck by several at once, it goes the way they push together
            this.swing.strike(x * x + z * z > 1.0E-4F ? (float) Mth.atan2(z, x) : way, all, this.hanging());
        }
    }

    /** Its lean, on the longest chain above all, that chain and the numbers beside it go past the box it is struck in. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(2.8, 3.0, 2.8);
    }

    /** Seen from as far as an armour stand. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double far = this.getBoundingBox().getSize() * 4.0 * 64.0;
        return distance < far * far;
    }
}
