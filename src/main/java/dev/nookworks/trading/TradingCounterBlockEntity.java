package dev.nookworks.trading;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import dev.nookworks.feature.Permission;
import dev.nookworks.machine.Readout;
import dev.nookworks.mixin.VillagerAccessor;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.registry.ModTrading;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.timeline.Timelines;
import dev.nookworks.Clamp;

/**
 * Trading Counter (取引カウンター): a shop counter set in front of a villager, over which the villager sells. The villager
 * stands behind it at full size, in the world, working at its own workstation; the counter takes payment put into it
 * and passes the goods out of its bottom.
 * <ul>
 * <li>It serves the grown villager with a trade standing in the cell behind it. The trades it makes are the ones ticked
 * in its screen, for that villager; another villager there starts with none ticked.</li>
 * <li>Once every {@link #INTERVAL} ticks it makes the first ticked trade, in the villager's own order, that is in stock,
 * paid for, and has room for its goods: one trade, as one made by hand - the stock used, the villager's experience
 * (and a level, in time), its experience orbs, and the reputation a trade gives to whoever set the counter down.</li>
 * <li>At that one's price: their reputation counts (a cured villager's discount), as it would by hand; the Hero of the
 * Village's does not, being theirs only while they are there. Demand raises prices as by hand - and with "Stop when
 * prices rise" ticked in its screen, a trade so raised waits until its price is back down to its own (the user,
 * 2026-10-31).</li>
 * <li>Stock comes back as vanilla's does: the villager restocks at its workstation in working hours, twice a day at most.
 * Nothing here hurries it. It says when it waits for that, and when the villager has no workstation to restock at.</li>
 * <li>It waits while the villager sleeps, while a player trades with it by hand, under a redstone signal, and where its
 * owner may not deal on the land (a claim mod asked as for placing a block where the villager stands).</li>
 * <li>A villager never traded with may have its trades drawn again from the screen (the librarian lottery, without
 * breaking its workstation): see {@link #reroll}.</li>
 * <li>Set in the house of one of an add-on's {@link Shopkeeper}s, the cell behind it inside, it is minded by whoever lives
 * there, who needs no cell to be kept in: called when a ticked trade is paid for, they come to the counter and sell
 * (the user, 2026-12-29). Where such a house is wanted and there is none, or they have nothing to sell, the add-on says
 * what to do; one never traded with may have its trades drawn again as a villager's (the user, 2026-12-31).</li>
 * </ul>
 * Payment in by hopper from the top and sides; goods out of the bottom. No power: the villager does the work.
 */
public class TradingCounterBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider, dev.nookworks.block.entity.Named, Readout {
    public static final int PAYMENT = 9;
    public static final int GOODS = 9;
    public static final int FIRST_GOODS = PAYMENT;
    /** One trade a second at most. */
    public static final int INTERVAL = 20;
    /** How long a claim's answer is trusted before it is asked again. */
    private static final int ASK_AGAIN = 600;
    /** Not yet asked (for this villager): a time no game reaches, so no subtraction from it can overflow. */
    private static final long NEVER = -1L;
    /** Half a second between re-rolls at most, whoever clicks: a double click, or a click held on the button, is one. */
    public static final int REROLL_PAUSE = 10;
    /** How often it looks whether it stands in somebody's house: a look goes over a whole room. */
    private static final int SEEK = 100;
    /** How long whoever lives there may take to come to the counter before it says that they cannot. */
    public static final int LONG_WAY = 1200;
    /** So near the middle of the cell, in blocks, they are at the counter: another may stand in the cell itself. */
    private static final double AT_COUNTER = 1.5;
    private static final int[] IN = range(0, PAYMENT);
    private static final int[] OUT = range(FIRST_GOODS, FIRST_GOODS + GOODS);

    /** What it is doing, or what it waits for: its screen and Jade say so. */
    public enum Status {
        TRADING, NO_VILLAGER, NOT_A_TRADER, SLEEPING, BUSY, HELD, NOT_ALLOWED, NOTHING_TICKED, OUT_OF_STOCK, NO_WORKSTATION,
        NO_PAYMENT, GOODS_FULL, PRICE_UP,
        // of a Shopkeeper's house (saved by place: new ones go last)
        NOBODY_HOME, HOUSE_AMISS, UPSET, DEALING, COMING, CANNOT_COME, RESTOCKING, NO_HOUSE, NO_TRADES;

        public Component text() {
            return Component.translatable("gui.nookworks.trading_counter.status." + this.name().toLowerCase(Locale.ROOT));
        }
    }

    /**
     * Whether whoever minds it may have their trades re-rolled, or why not: the screen's button says so. {@link #NONE}: there
     * is no such button, as in the house of a {@link Shopkeeper} whose trades are not drawn by lot.
     */
    public enum Reroll {
        OK, NO_VILLAGER, NO_PROFESSION, TRADED, SLEEPING, BUSY, NONE;

        /** Of a villager; with {@code house}, of one who lives there. */
        public Component text(boolean house) {
            if (house && this == BUSY) {
                return Status.DEALING.text();
            }
            String of = house && (this == OK || this == NO_PROFESSION || this == TRADED) ? ".house" : "";
            return Component.translatable("gui.nookworks.trading_counter.reroll." + this.name().toLowerCase(Locale.ROOT) + of);
        }
    }

    private final NonNullList<ItemStack> items = NonNullList.withSize(PAYMENT + GOODS, ItemStack.EMPTY);
    /**
     * Whether a trade whose price demand has raised waits until it is back at its own price (the user, 2026-10-31:
     * 「現在の値段より高くなったら取引をやめる（もとの値段以下になったら取引を再開）」); off, as by hand, it trades at
     * whatever the price is. Its own price is the base less the owner's discount: only demand's rise counts.
     */
    private boolean pauseWhenDear;
    private @Nullable UUID owner;
    /** The villager it serves, and the offers ticked for it - by place in its list, and what each was, to catch a list that changed. */
    private @Nullable UUID villager;
    private final List<Integer> ticked = new ArrayList<>();
    private final List<String> tickedWhat = new ArrayList<>();
    /** What an offer looked at reads as, by the offer itself: written out again each second for every tick, it was work for nothing. */
    private final Map<MerchantOffer, String> known = new WeakHashMap<>();
    private Status status = Status.NO_VILLAGER;
    private int villagerLevel;
    private long askedAt = NEVER;
    private boolean allowed;
    /** When its villager's trades were last re-rolled (not saved: a reload only lets the next click through sooner). */
    private long rerolledAt = NEVER;
    /** Whether it stands in a house of a {@link Shopkeeper}'s, and who that is, as last looked for: not saved, looked for again. */
    private boolean inHouse;
    private @Nullable Shopkeeper keeper;
    private long soughtAt = NEVER;
    /** What an add-on says to do there for one of theirs to sell, as last asked: see {@link Shopkeeper.Houses#hint}. */
    private @Nullable Component hint;
    private long hintedAt = NEVER;
    /** Since when they have been called to the counter and not come; {@link #NEVER} while they are not. */
    private long calledSince = NEVER;

    public TradingCounterBlockEntity(BlockPos pos, BlockState state) {
        super(ModTrading.TRADING_COUNTER_ENTITY.get(), pos, state);
    }

    private static int[] range(int from, int to) {
        int[] out = new int[to - from];
        for (int i = 0; i < out.length; i++) {
            out[i] = from + i;
        }
        return out;
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        this.setChanged();
    }

    public @Nullable UUID owner() {
        return this.owner;
    }

    public Status status() {
        return this.status;
    }

    public List<Integer> ticked() {
        return List.copyOf(this.ticked);
    }

    // ---- the villager ----

    /** The cell the villager stands in: behind the counter, away from its front. */
    public static BlockPos stand(BlockPos counter, BlockState state) {
        return counter.relative(state.getValue(TradingCounterBlock.FACING).getOpposite());
    }

    /**
     * The villager standing behind {@code pos}'s counter, or null: one whose feet are in the cell (on its floor, or on a
     * slab or carpet in it) - not one brushing past in the next cell, nor one walking along a wall's top behind the
     * counter, either of which would wipe the ticks; the nearest the middle, should more crowd in.
     */
    public static @Nullable Villager behind(Level level, BlockPos pos, BlockState state) {
        BlockPos cell = stand(pos, state);
        Vec3 middle = Vec3.atBottomCenterOf(cell);
        AABB feet = new AABB(cell);
        Villager best = null;
        for (Villager v : level.getEntitiesOfClass(Villager.class, feet, v -> v.isAlive() && feet.contains(v.position()))) {
            if (best == null || v.distanceToSqr(middle) < best.distanceToSqr(middle)) {
                best = v;
            }
        }
        return best;
    }

    /** Whoever sells over it: the villager behind it, or the {@link Shopkeeper} whose house it stands in. One of them. */
    private record Minder(@Nullable Villager villager, @Nullable Shopkeeper keeper) {
        AbstractVillager body() {
            return this.villager != null ? this.villager : this.keeper.body();
        }
    }

    /**
     * Who minds it now, or null for nobody. The one it has served stays, as long as they are there: a villager that steps
     * into the cell of a house's counter does not wipe the ticks, nor does the house's owner take over a villager's.
     */
    private @Nullable Minder minder(ServerLevel level, BlockPos pos, BlockState state) {
        Villager v = behind(level, pos, state);
        if (v != null && v.getUUID().equals(this.villager)) {
            return new Minder(v, null);
        }
        Shopkeeper k = this.keeper(level, stand(pos, state));
        if (k != null && (v == null || k.body().getUUID().equals(this.villager) && !this.ticked.isEmpty())) {
            return new Minder(null, k);
        }
        return v == null ? null : new Minder(v, null);
    }

    /** The {@link Shopkeeper} in whose house {@code cell} is, looked for now and then; null for none, or nobody at home there. */
    private @Nullable Shopkeeper keeper(ServerLevel level, BlockPos cell) {
        long now = level.getGameTime();
        if (this.soughtAt == NEVER || now < this.soughtAt || now - this.soughtAt >= SEEK) {
            this.soughtAt = now;
            Shopkeeper.House house = Shopkeepers.at(level, cell);
            this.inHouse = house != null;
            this.keeper = house == null ? null : house.keeper();
        }
        if (this.keeper != null && (!this.keeper.body().isAlive() || this.keeper.body().level() != level)) {
            this.keeper = null; // gone, or its chunk is: found again as a new one when that is back
        }
        return this.keeper;
    }

    /** It looks again whose house it stands in, now: somebody has just moved in, or opens its screen. */
    void seekAgain() {
        this.soughtAt = NEVER;
        this.hintedAt = NEVER;
    }

    /** What an add-on says to do at {@code cell} for one of theirs to sell there, asked now and then; null for nothing. */
    private @Nullable Component hint(ServerLevel level, BlockPos cell) {
        long now = level.getGameTime();
        if (this.hintedAt == NEVER || now < this.hintedAt || now - this.hintedAt >= SEEK) {
            this.hintedAt = now;
            this.hint = Shopkeepers.hint(level, cell);
        }
        return this.hint;
    }

    /** The {@link Shopkeeper} who minds it, or null: nobody, or a villager. */
    @Nullable Shopkeeper keptBy(ServerLevel level) {
        Minder minder = this.minder(level, this.worldPosition, this.getBlockState());
        return minder == null ? null : minder.keeper();
    }

    /** Whether they stand at the counter before {@code cell}: in it, or beside it. */
    static boolean atCounter(Shopkeeper keeper, BlockPos cell) {
        return cell.closerToCenterThan(keeper.body().position(), AT_COUNTER);
    }

    /** A villager that trades: grown, with a profession other than none or nitwit. */
    public static boolean trades(Villager v) {
        var profession = v.getVillagerData().profession();
        return !v.isBaby() && !profession.is(VillagerProfession.NONE) && !profession.is(VillagerProfession.NITWIT);
    }

    /** {@code v}'s reputation with whoever set the counter down: what makes their price, as by hand. */
    public int reputation(Villager v) {
        return this.owner == null ? 0 : v.getGossips().getReputation(this.owner, t -> true);
    }

    public boolean pausesWhenDear() {
        return this.pauseWhenDear;
    }

    /** Ticks or unticks "Stop when prices rise": from the screen. */
    public void togglePauseWhenDear() {
        this.pauseWhenDear = !this.pauseWhenDear;
        this.setChanged();
    }

    /** What {@code offer} asks first at {@code reputation} with no rise from demand: the price it comes back down to. */
    public static int ownPrice(MerchantOffer offer, int reputation) {
        ItemCost cost = offer.getItemCostA();
        int special = -Mth.floor(reputation * offer.getPriceMultiplier());
        return Clamp.clamp(cost.count() + special, 1, cost.itemStack().getMaxStackSize());
    }

    /** Whether demand has raised {@code offer}'s price above its own at {@code reputation}. */
    public static boolean dear(MerchantOffer offer, int reputation) {
        return price(offer, reputation) > ownPrice(offer, reputation);
    }

    /**
     * What {@code offer} asks first at {@code reputation}: vanilla's price - its base, raised by demand - lowered by the
     * reputation as vanilla lowers it for a player who comes to trade, between one and a stack.
     */
    public static int price(MerchantOffer offer, int reputation) {
        ItemCost cost = offer.getItemCostA();
        int base = cost.count();
        int demand = Math.max(0, Mth.floor(base * offer.getDemand() * offer.getPriceMultiplier()));
        int special = -Mth.floor(reputation * offer.getPriceMultiplier());
        return Clamp.clamp(base + demand + special, 1, cost.itemStack().getMaxStackSize());
    }

    /**
     * What an offer is, to tell it from another: all it asks (at its base price) and all it gives, components and all -
     * a librarian's book re-rolled to another enchantment is another trade, and is not made on the old one's tick. Its
     * uses, demand and the price they make are left out: they change while it stays the same trade. Written out with
     * its keys in order, so the same trade reads the same after a reload.
     */
    private static String what(MerchantOffer offer, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        StringBuilder out = new StringBuilder();
        canonical(ItemCost.CODEC.encodeStart(ops, offer.getItemCostA()).result().orElse(null), out);
        out.append('+');
        offer.getItemCostB().ifPresent(b -> canonical(ItemCost.CODEC.encodeStart(ops, b).result().orElse(null), out));
        out.append('>');
        canonical(ItemStack.CODEC.encodeStart(ops, offer.getResult()).result().orElse(null), out);
        return out.toString();
    }

    private static void canonical(@Nullable Tag tag, StringBuilder out) {
        if (tag instanceof CompoundTag compound) {
            out.append('{');
            compound.keySet().stream().sorted().forEach(key -> {
                out.append(key).append(':');
                canonical(compound.get(key), out);
                out.append(',');
            });
            out.append('}');
        } else if (tag instanceof ListTag list) {
            out.append('[');
            for (Tag each : list) {
                canonical(each, out);
                out.append(',');
            }
            out.append(']');
        } else {
            out.append(tag);
        }
    }

    // ---- working ----

    public static void serverTick(Level level, BlockPos pos, BlockState state, TradingCounterBlockEntity counter) {
        if (Math.floorMod(level.getGameTime() + pos.hashCode(), INTERVAL) == 0 && level instanceof ServerLevel server) {
            counter.work(server, pos, state);
        }
    }

    /** A turn of its work: at most one trade. Public for the tests, which turn it when they like. */
    public void work(ServerLevel level, BlockPos pos, BlockState state) {
        Status now = this.turn(level, pos, state);
        if (now != this.status) {
            this.status = now;
            this.setChanged();
        }
    }

    private Status turn(ServerLevel level, BlockPos pos, BlockState state) {
        long called = this.calledSince;
        this.calledSince = NEVER; // unless they are called this turn again
        Minder minder = this.minder(level, pos, state);
        if (minder == null) {
            return this.inHouse ? Status.NOBODY_HOME : this.hint(level, stand(pos, state)) != null ? Status.NO_HOUSE : Status.NO_VILLAGER;
        }
        Villager v = minder.villager();
        Shopkeeper keeper = minder.keeper();
        if (v != null && !trades(v)) {
            return Status.NOT_A_TRADER;
        }
        if (!minder.body().getUUID().equals(this.villager)) {
            this.serve(minder.body());
        }
        MerchantOffers offers = minder.body().getOffers();
        this.forgetChanged(offers, level.registryAccess()); // before any waiting, so the screen never shows a stale tick long
        int level0 = levelOf(minder.body());
        if (level0 > this.villagerLevel) {
            // a level up: the little bell on the counter rings (once: the level is saved, so a reload does not ring it again)
            level.playSound(null, pos, ModSounds.TRADING_COUNTER_BELL.get(), SoundSource.BLOCKS, 0.6F, 1.6F);
        }
        if (level0 != this.villagerLevel) {
            this.villagerLevel = level0;
            this.setChanged();
        }
        if (level.hasNeighborSignal(pos)) {
            return Status.HELD;
        }
        Shopkeeper.Refusal refusal = keeper == null ? null : keeper.refuses(this.owner);
        if (refusal != null) {
            return refusal == Shopkeeper.Refusal.UPSET ? Status.UPSET : Status.HOUSE_AMISS;
        }
        if (minder.body().isSleeping()) {
            return Status.SLEEPING;
        }
        if (minder.body().isTrading()) {
            return keeper == null ? Status.BUSY : Status.DEALING;
        }
        BlockPos cell = stand(pos, state);
        if (!this.allowed(level, v == null ? claimed(level, cell, keeper) : v.blockPosition())) {
            return Status.NOT_ALLOWED;
        }
        if (offers.isEmpty()) {
            return Status.NO_TRADES; // one with no job yet: there is nothing to tick
        }
        if (this.ticked.isEmpty()) {
            return Status.NOTHING_TICKED;
        }
        int reputation = v == null ? 0 : this.reputation(v);
        boolean inStock = false;
        boolean full = false;
        boolean unpaid = false;
        for (int index : this.ticked) {
            MerchantOffer offer = offers.get(index);
            if (offer.isOutOfStock()) {
                continue;
            }
            inStock = true;
            if (v != null && this.pauseWhenDear && dear(offer, reputation)) {
                continue; // dearer than its own price: it waits for demand to fall at the villager's restocks
            }
            int priceA = keeper == null ? price(offer, reputation) : price(offer, keeper);
            if (!this.pay(offer, priceA, false)) {
                unpaid = true;
                continue;
            }
            ItemStack goods = offer.assemble();
            if (!this.store(goods, false)) {
                full = true;
                continue;
            }
            if (keeper != null) {
                keeper.come(cell);
                if (!atCounter(keeper, cell)) {
                    long now = level.getGameTime();
                    this.calledSince = called == NEVER || called > now ? now : called;
                    return now - this.calledSince < LONG_WAY ? Status.COMING : Status.CANNOT_COME;
                }
            }
            this.pay(offer, priceA, true);
            this.store(goods, true);
            offer.increaseUses();
            if (v != null) {
                ((VillagerAccessor) v).nookworks$rewardTradeXp(offer); // its experience, a level waiting, its orbs: as by hand
                if (this.owner != null) {
                    v.getGossips().add(this.owner, GossipType.TRADING, 2); // the reputation a trade gives (ReputationEventType.TRADE)
                }
                level.broadcastEntityEvent(v, (byte) 14); // the sparkle a trade gives
            } else {
                keeper.sold(offer);
                sparkle(level, keeper.body());
            }
            // its owner's own count: no player traded, so not vanilla's traded_with_villager (DECISIONS, the Trading Counter)
            dev.nookworks.feature.OwnerCredits.custom(level, this.owner, dev.nookworks.registry.ModStats.COUNTER_TRADES, 1);
            level.playSound(null, this.worldPosition, ModSounds.TRADING_COUNTER_SOLD.get(), SoundSource.BLOCKS, 0.6F, level.getRandom().nextFloat() * 0.1F + 0.95F);
            this.setChanged();
            return Status.TRADING;
        }
        if (!inStock) {
            return v == null ? Status.RESTOCKING
                    : v.getBrain().getMemory(MemoryModuleType.JOB_SITE).isPresent() ? Status.OUT_OF_STOCK : Status.NO_WORKSTATION;
        }
        // what holds it up: goods with no room, else payment missing for a trade at its price, else every trade dear
        return full ? Status.GOODS_FULL : unpaid ? Status.NO_PAYMENT : Status.PRICE_UP;
    }

    /** The green sparkle a villager's trade gives, round one who is none and knows no such event. */
    private static void sparkle(ServerLevel level, AbstractVillager body) {
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, body.getX(), body.getY() + body.getBbHeight() * 0.7, body.getZ(), 5, 0.4, 0.4, 0.4, 0.0);
    }

    /** What {@code offer} asks first of whoever set the counter down, by the {@link Shopkeeper} who minds it. */
    private int price(MerchantOffer offer, Shopkeeper keeper) {
        return Clamp.clamp(keeper.price(offer, this.owner), 1, offer.getItemCostA().itemStack().getMaxStackSize());
    }

    /** A villager's level; 0 of whoever has none. */
    private static int levelOf(AbstractVillager who) {
        return who instanceof Villager v ? v.getVillagerData().level() : 0;
    }

    /** Another minds it: their own offers, none ticked, the claim asked again where they stand. */
    private void serve(AbstractVillager v) {
        this.villager = v.getUUID();
        this.ticked.clear();
        this.tickedWhat.clear();
        this.villagerLevel = levelOf(v);
        this.askedAt = NEVER;
        this.setChanged();
    }

    /** Ticks that no longer point at what was ticked - the list grew short, or another trade stands there - dropped. */
    private void forgetChanged(MerchantOffers offers, HolderLookup.Provider registries) {
        for (int i = this.ticked.size() - 1; i >= 0; i--) {
            int index = this.ticked.get(i);
            MerchantOffer offer = index < 0 || index >= offers.size() ? null : offers.get(index);
            String was = this.tickedWhat.get(i);
            if (offer != null && was.equals(this.known.get(offer))) {
                continue; // the very offer looked at before: what it asks and gives does not change in it
            }
            if (offer == null || !what(offer, registries).equals(was)) {
                this.ticked.remove(i);
                this.tickedWhat.remove(i);
                this.setChanged();
            } else {
                this.known.put(offer, was);
            }
        }
    }

    /**
     * Where the claim is asked about for one who goes about: the place behind the counter - or over it, where a chest or the
     * like stands in it. The asking takes the block out and puts it back ({@link Permission#mayPlace}), with a new block entity,
     * and that shuts the screen of whoever has the chest open: every half minute, as it is asked again.
     */
    private static BlockPos claimed(ServerLevel level, BlockPos cell, Shopkeeper keeper) {
        for (BlockPos at : List.of(cell, cell.above())) {
            if (!level.getBlockState(at).hasBlockEntity()) {
                return at;
            }
        }
        return keeper.body().blockPosition();
    }

    /**
     * Whether its owner may deal with a villager who stands at {@code at}: asked of claim mods as placing a block there
     * would be, for its owner - with no owner (set down by a machine or a command), for an anonymous one, as other
     * machines ask. Asked again now and then, and for a new villager.
     */
    private boolean allowed(ServerLevel level, BlockPos at) {
        long now = level.getGameTime();
        if (this.askedAt == NEVER || now < this.askedAt || now - this.askedAt >= ASK_AGAIN) {
            this.askedAt = now;
            this.allowed = Permission.mayPlace(level, at, Direction.UP, Permission.actor(level, this.owner));
        }
        return this.allowed;
    }

    /**
     * Whether the payment slots hold {@code priceA} of what {@code offer} asks first and all it asks second (counted out
     * of the same stacks, should both ask for the same thing); with {@code take}, taken from them.
     */
    private boolean pay(MerchantOffer offer, int priceA, boolean take) {
        List<ItemStack> purse = new ArrayList<>(PAYMENT);
        for (int slot = 0; slot < PAYMENT; slot++) {
            purse.add(this.items.get(slot).copy());
        }
        boolean paid = takeFrom(purse, offer.getItemCostA(), priceA)
                && offer.getItemCostB().map(b -> takeFrom(purse, b, b.count())).orElse(true);
        if (paid && take) {
            for (int slot = 0; slot < PAYMENT; slot++) {
                this.items.set(slot, purse.get(slot).isEmpty() ? ItemStack.EMPTY : purse.get(slot));
            }
        }
        return paid;
    }

    private static boolean takeFrom(List<ItemStack> purse, ItemCost cost, int count) {
        int need = count;
        for (ItemStack stack : purse) {
            if (need > 0 && !stack.isEmpty() && cost.test(stack)) {
                int n = Math.min(need, stack.getCount());
                stack.shrink(n);
                need -= n;
            }
        }
        return need <= 0;
    }

    /** Whether {@code goods} fit in the goods slots (filling a like stack first); with {@code put}, put there. */
    private boolean store(ItemStack goods, boolean put) {
        ItemStack left = goods.copy();
        List<ItemStack> shelf = new ArrayList<>(GOODS);
        for (int slot = FIRST_GOODS; slot < FIRST_GOODS + GOODS; slot++) {
            shelf.add(this.items.get(slot).copy());
        }
        for (ItemStack stack : shelf) {
            if (!left.isEmpty() && !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, left)) {
                int n = Math.min(left.getCount(), stack.getMaxStackSize() - stack.getCount());
                stack.grow(n);
                left.shrink(n);
            }
        }
        for (int i = 0; i < shelf.size() && !left.isEmpty(); i++) {
            if (shelf.get(i).isEmpty()) {
                shelf.set(i, left.copy());
                left.setCount(0);
            }
        }
        if (left.isEmpty() && put) {
            for (int i = 0; i < GOODS; i++) {
                this.items.set(FIRST_GOODS + i, shelf.get(i));
            }
        }
        return left.isEmpty();
    }

    /**
     * Ticks or unticks the offer at {@code index} of whoever minds it now: from the screen. Ticks are kept in the order of
     * their own list, which is the order they are tried in.
     */
    public void toggle(int index) {
        if (!(this.level instanceof ServerLevel level)) {
            return;
        }
        Minder minder = this.minder(level, this.worldPosition, this.getBlockState());
        if (minder == null || minder.villager() != null && !trades(minder.villager())) {
            return;
        }
        if (!minder.body().getUUID().equals(this.villager)) {
            this.serve(minder.body());
        }
        MerchantOffers offers = minder.body().getOffers();
        this.forgetChanged(offers, level.registryAccess()); // a stale tick at this place is gone, not unticked in its stead
        if (index < 0 || index >= offers.size()) {
            return;
        }
        int at = this.ticked.indexOf(index);
        if (at >= 0) {
            this.ticked.remove(at);
            this.tickedWhat.remove(at);
        } else {
            int insert = 0;
            while (insert < this.ticked.size() && this.ticked.get(insert) < index) {
                insert++;
            }
            this.ticked.add(insert, index);
            this.tickedWhat.add(insert, what(offers.get(index), level.registryAccess()));
        }
        this.setChanged();
    }

    // ---- re-rolling ----

    /**
     * Whether {@code v}, the villager behind it, may have its trades re-rolled, or why not. Vanilla's own test for a
     * villager that has not settled into its job ({@code ResetProfession}, which lets one go that loses its workstation):
     * a profession, not none or nitwit, no experience and the first level - once traded with, its trades stay. Nor while
     * it sleeps, or while a player trades with it: their screen shows the old list, its offers carrying their discount.
     */
    public static Reroll rerollable(@Nullable Villager v) {
        if (v == null) {
            return Reroll.NO_VILLAGER;
        }
        if (!trades(v)) {
            return Reroll.NO_PROFESSION;
        }
        if (v.getVillagerXp() > 0 || v.getVillagerData().level() > 1) {
            return Reroll.TRADED;
        }
        if (v.isSleeping()) {
            return Reroll.SLEEPING;
        }
        return v.isTrading() ? Reroll.BUSY : Reroll.OK;
    }

    /** The same of the {@link Shopkeeper} whose house it stands in, who says so themselves. */
    public static Reroll rerollable(Shopkeeper keeper) {
        Shopkeeper.Redraw may = keeper.redraws();
        if (may == null) {
            return Reroll.NONE;
        }
        if (keeper.body().getOffers().isEmpty()) {
            return Reroll.NO_PROFESSION;
        }
        if (may == Shopkeeper.Redraw.TRADED) {
            return Reroll.TRADED;
        }
        return keeper.body().isTrading() ? Reroll.BUSY : Reroll.OK;
    }

    /**
     * The screen's re-roll button, clicked by {@code player}: whoever minds it draws their trades again, a
     * {@link Shopkeeper} in their own way (the user, 2026-12-31, of Nook Endear's small endermen). A villager draws its first level's trades, as vanilla draws them when it takes its job - what breaking its workstation and setting it back does, without
     * the waiting (a librarian's book rolls again). Only for one {@link #rerollable}, and only where {@code player} may
     * deal with it as the counter's Mob Bottle does: asked of claim mods as placing a block where it stands (behind the
     * counter, for one who goes about) - and not in adventure mode, where a workstation could not be broken either. Once every {@link #REROLL_PAUSE} ticks at most. The
     * ticks for it go, the offers they were made on being gone. Returns whether it re-rolled.
     */
    public boolean reroll(Player player) {
        if (!(this.level instanceof ServerLevel level)) {
            return false;
        }
        Shopkeeper keeper = this.keptBy(level);
        Villager v = keeper != null ? null : behind(level, this.worldPosition, this.getBlockState());
        Reroll why = keeper != null ? rerollable(keeper) : rerollable(v);
        if (why == Reroll.NONE) {
            return false; // what they deal in is not drawn by lot, and their counter's screen has no such button
        }
        if (why != Reroll.OK) {
            player.sendOverlayMessage(why.text(keeper != null)); // the screen greys its button, but what it shows may be a moment old
            return false;
        }
        long now = level.getGameTime();
        if (this.rerolledAt != NEVER && now >= this.rerolledAt && now - this.rerolledAt < REROLL_PAUSE) {
            return false;
        }
        BlockPos at = keeper != null ? claimed(level, stand(this.worldPosition, this.getBlockState()), keeper) : v.blockPosition();
        if (!player.mayBuild() || !Permission.mayPlace(level, at, Direction.UP, player)) {
            player.sendOverlayMessage(Component.translatable("message.nookworks.trading_counter.not_yours"));
            return false;
        }
        this.rerolledAt = now;
        if (keeper != null) {
            keeper.redraw();
        } else {
            v.setOffers(new MerchantOffers());
            ((VillagerAccessor) v).nookworks$updateTrades(level);
        }
        this.serve(keeper != null ? keeper.body() : v); // nothing ticked
        if (this.status != Status.HELD && this.status != Status.NOT_ALLOWED) {
            this.status = Status.NOTHING_TICKED; // as its next turn would say, not "trading" a second longer
        }
        if (keeper != null) {
            level.playSound(null, keeper.body(), keeper.body().getNotifyTradeSound(), SoundSource.NEUTRAL, 1.0F, 1.0F);
            sparkle(level, keeper.body());
            return true;
        }
        SoundEvent work = v.getVillagerData().profession().value().workSound(); // a librarian's turning pages
        level.playSound(null, v, work != null ? work : SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 1.0F);
        level.broadcastEntityEvent(v, (byte) 14); // a green sparkle, as a trade gives
        return true;
    }

    // ---- what the screen shows ----

    /**
     * How many more times {@code v} may restock today, worked out as vanilla's {@code Villager.shouldRestock} would see
     * it at its next look - a new day (or half a day since the last restock) starts the count again - without making
     * that look, which would change the villager's bookkeeping: vanilla only counts again when the villager checks.
     */
    public static int restocksLeft(ServerLevel level, Villager v) {
        VillagerAccessor books = (VillagerAccessor) v;
        boolean newDay = level.getGameTime() > books.nookworks$lastRestockGameTime() + 12000L;
        long checked = books.nookworks$lastRestockCheckDay();
        long today = level.registryAccess().get(Timelines.OVERWORLD_DAY)
                .map(timeline -> timeline.value().getPeriodCount(level.clockManager())).orElse(0);
        newDay |= checked > 0L && today > checked;
        return newDay ? 2 : Math.max(0, 2 - books.nookworks$restocksToday());
    }

    /** As its screen shows it, for the player looking: who minds it and their offers, at the owner's prices, and what is ticked. */
    public TradingCounterView view() {
        if (!(this.level instanceof ServerLevel level)) {
            return TradingCounterView.EMPTY;
        }
        Minder minder = this.minder(level, this.worldPosition, this.getBlockState());
        BlockPos cell = stand(this.worldPosition, this.getBlockState());
        if (minder == null) {
            Optional<Component> hint = Optional.ofNullable(this.hint(level, cell));
            boolean house = this.inHouse || hint.isPresent();
            return new TradingCounterView(Optional.empty(), 0, 0, new MerchantOffers(), List.of(), List.of(), this.status.ordinal(), 0, false,
                    (house ? Reroll.NONE : Reroll.NO_VILLAGER).ordinal(), this.pauseWhenDear, house, 0, hint);
        }
        if (minder.keeper() != null) {
            Shopkeeper keeper = minder.keeper();
            AbstractVillager body = keeper.body();
            MerchantOffers offers = body.getOffers();
            return new TradingCounterView(Optional.of(body.getDisplayName()), 0, 0, offers.copy(), offers.stream().map(o -> price(o, keeper)).toList(),
                    body.getUUID().equals(this.villager) ? List.copyOf(this.ticked) : List.of(), this.status.ordinal(), 0, false,
                    rerollable(keeper).ordinal(), this.pauseWhenDear, true, (int) Math.clamp((keeper.restocksIn() + 19) / 20, 0, Integer.MAX_VALUE),
                    offers.isEmpty() ? Optional.ofNullable(this.hint(level, cell)) : Optional.empty());
        }
        Villager v = minder.villager();
        if (!trades(v)) {
            // a child, a nitwit or one with no job yet: named, as it stands there, with no trades - not "no villager"
            return new TradingCounterView(Optional.of(v.getDisplayName()), 0, 0, new MerchantOffers(), List.of(), List.of(),
                    this.status.ordinal(), 0, false, Reroll.NO_PROFESSION.ordinal(), this.pauseWhenDear, false, 0, Optional.empty());
        }
        MerchantOffers offers = v.getOffers();
        int reputation = this.reputation(v);
        List<Integer> prices = new ArrayList<>(offers.size());
        for (MerchantOffer offer : offers) {
            prices.add(price(offer, reputation));
        }
        boolean same = v.getUUID().equals(this.villager);
        return new TradingCounterView(Optional.of(v.getDisplayName()), v.getVillagerData().level(), v.getVillagerXp(), offers.copy(), prices,
                same ? List.copyOf(this.ticked) : List.of(), this.status.ordinal(), restocksLeft(level, v),
                v.getBrain().getMemory(MemoryModuleType.JOB_SITE).isPresent(), rerollable(v).ordinal(), this.pauseWhenDear, false, 0,
                Optional.empty());
    }

    @Override
    public void readout(Consumer<Component> lines) {
        lines.accept(this.status.text());
    }

    // ---- menu ----

    @Override
    public Component getDisplayName() {
        return this.getName();
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        this.seekAgain();
        return new TradingCounterMenu(containerId, inventory, this, this);
    }

    // ---- saving ----

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, this.items);
        output.storeNullable("Owner", UUIDUtil.CODEC, this.owner);
        output.storeNullable("Villager", UUIDUtil.CODEC, this.villager);
        output.putIntArray("Ticked", this.ticked.stream().mapToInt(Integer::intValue).toArray());
        output.store("TickedWhat", com.mojang.serialization.Codec.STRING.listOf(), List.copyOf(this.tickedWhat));
        output.putInt("Status", this.status.ordinal());
        output.putInt("VillagerLevel", this.villagerLevel);
        if (this.pauseWhenDear) {
            output.putBoolean("pause_when_dear", true);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.items.clear();
        ContainerHelper.loadAllItems(input, this.items);
        this.owner = input.read("Owner", UUIDUtil.CODEC).orElse(null);
        this.villager = input.read("Villager", UUIDUtil.CODEC).orElse(null);
        this.pauseWhenDear = input.getBooleanOr("pause_when_dear", false);
        this.ticked.clear();
        this.tickedWhat.clear();
        // As saved - or as an item's block_entity_data, which any creative player can write - so only places an offer
        // can have, each once, in order: a -1 here once stopped the server on the counter's next tick.
        int[] ticks = input.getIntArray("Ticked").orElse(new int[0]);
        List<String> what = input.read("TickedWhat", com.mojang.serialization.Codec.STRING.listOf()).orElse(List.of());
        for (int i = 0; i < ticks.length && i < what.size(); i++) {
            int index = ticks[i];
            if (index < 0 || index >= TradingCounterMenu.MAX_OFFERS || this.ticked.contains(index)) {
                continue;
            }
            int at = 0;
            while (at < this.ticked.size() && this.ticked.get(at) < index) {
                at++;
            }
            this.ticked.add(at, index);
            this.tickedWhat.add(at, what.get(i));
        }
        Status[] all = Status.values();
        this.status = all[Clamp.clamp(input.getIntOr("Status", Status.NO_VILLAGER.ordinal()), 0, all.length - 1)];
        this.villagerLevel = input.getIntOr("VillagerLevel", 0);
    }

    // ---- container: payment in from the top and sides, goods out of the bottom ----

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUT : IN;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return slot < PAYMENT && side != Direction.DOWN;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot >= FIRST_GOODS && side == Direction.DOWN;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot < PAYMENT;
    }

    @Override
    public int getContainerSize() {
        return this.items.size();
    }

    @Override
    public boolean isEmpty() {
        return this.items.stream().allMatch(ItemStack::isEmpty);
    }

    @Override
    public ItemStack getItem(int slot) {
        return this.items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        ItemStack taken = ContainerHelper.removeItem(this.items, slot, count);
        if (!taken.isEmpty()) {
            this.setChanged();
        }
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(this.items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        this.items.set(slot, stack);
        this.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        this.items.clear();
        this.setChanged();
    }
}
