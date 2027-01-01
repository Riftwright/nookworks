package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;
import static dev.nookworks.gametest.TransportTests.countIn;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModTrading;
import dev.nookworks.trading.Shopkeeper;
import dev.nookworks.trading.Shopkeepers;
import dev.nookworks.trading.TradingCounterBlock;
import dev.nookworks.trading.TradingCounterBlockEntity;
import dev.nookworks.trading.TradingCounterBlockEntity.Reroll;
import dev.nookworks.trading.TradingCounterBlockEntity.Status;
import dev.nookworks.trading.TradingCounterMenu;
import dev.nookworks.trading.TradingCounterView;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;

/**
 * A Trading Counter in the house of one who minds it (the user, 2026-12-29: Nook Endear's small endermen), with a stand-in
 * for an add-on's: a wandering trader as the dweller, the house whatever cells a test says. They are called when a ticked
 * trade is paid for, sell from the counter alone, and stay whom it serves while a villager passes; why they do not sell is
 * said; a bottle moves one in where nobody lives. Where a house of theirs is wanted the add-on's own words say so, and one
 * never traded with has its trades drawn again by the button a villager's counter has (the user, 2026-12-31).
 */
final class ShopkeeperTests {
    /** The counter faces north, the place behind it south of it. */
    private static final BlockPos COUNTER = new BlockPos(3, 1, 2);
    private static final BlockPos CELL = new BlockPos(3, 1, 3);
    private static final BlockPos FAR = new BlockPos(6, 1, 6);

    static void register() {
        test("shopkeeper_comes_when_paid_and_sells_at_the_counter", ShopkeeperTests::comes);
        test("shopkeeper_counter_leaves_a_chest_behind_it_open", ShopkeeperTests::chestBehind);
        test("shopkeeper_who_cannot_come_is_said_to", 1400, ShopkeeperTests::cannotCome);
        test("shopkeeper_says_why_nothing_is_sold", ShopkeeperTests::saysWhy);
        test("shopkeeper_keeps_the_counter_while_a_villager_passes", ShopkeeperTests::villagerPasses);
        test("shopkeeper_moves_in_by_bottle_where_nobody_lives", ShopkeeperTests::bottles);
        test("shopkeeper_counter_shows_neither_levels_nor_reroll", ShopkeeperTests::shown);
        test("shopkeeper_never_traded_with_is_rerolled", ShopkeeperTests::rerolled);
        test("shopkeeper_counter_says_what_an_add_on_wants_there", 300, ShopkeeperTests::hinted);
        test("shopkeeper_with_no_trades_is_said_to_sell_nothing", ShopkeeperTests::noTrades);
    }

    // ---- the stand-in ----

    /** The houses of the tests that run, by the place behind their counter. */
    private static final Map<BlockPos, Shopkeeper.House> HOUSES = new HashMap<>();
    /** What their add-on says to do there. */
    private static final Map<BlockPos, Component> HINTS = new HashMap<>();
    private static boolean registered;

    /** One who lives in a test's house. */
    private static final class Dweller implements Shopkeeper {
        private final AbstractVillager body;
        private @Nullable UUID upsetWith;
        private boolean amiss;
        private int called;
        private @Nullable BlockPos to;
        private int sold;
        private long restocksIn;
        /** Null: not drawn by lot. */
        private @Nullable Redraw redraws;
        private int drawn;

        private Dweller(AbstractVillager body) {
            this.body = body;
        }

        @Override
        public AbstractVillager body() {
            return this.body;
        }

        @Override
        public @Nullable Refusal refuses(@Nullable UUID owner) {
            return this.amiss ? Refusal.HOUSE_AMISS : owner != null && owner.equals(this.upsetWith) ? Refusal.UPSET : null;
        }

        @Override
        public void come(BlockPos cell) {
            this.called++;
            this.to = cell;
        }

        @Override
        public void sold(MerchantOffer offer) {
            this.sold++;
            this.restocksIn = 12000;
        }

        @Override
        public long restocksIn() {
            return this.restocksIn;
        }

        @Override
        public @Nullable Redraw redraws() {
            return this.redraws;
        }

        @Override
        public void redraw() {
            this.drawn++;
            this.body.getOffers().clear();
            this.body.getOffers().add(diamond(this.drawn));
        }
    }

    private static void registerHouses() {
        if (!registered) {
            registered = true;
            Shopkeepers.register(new Shopkeeper.Houses() {
                @Override
                public Shopkeeper.@Nullable House at(ServerLevel level, BlockPos at) {
                    return HOUSES.get(at);
                }

                @Override
                public boolean takes(EntityType<?> type) {
                    return type == EntityTypes.WANDERING_TRADER;
                }

                @Override
                public void moveIn(ServerLevel level, BlockPos at, Entity newcomer) {
                    HOUSES.put(at, new Shopkeeper.House(new Dweller((AbstractVillager) newcomer)));
                }

                @Override
                public @Nullable Component hint(ServerLevel level, BlockPos at) {
                    return HINTS.get(at);
                }
            });
        }
    }

    private static void house(GameTestHelper helper, BlockPos cell, @Nullable Shopkeeper keeper) {
        registerHouses();
        BlockPos at = helper.absolutePos(cell);
        HOUSES.put(at, new Shopkeeper.House(keeper));
        AfterTest.undo(helper, () -> HOUSES.remove(at));
    }

    /** A trader at {@code at} with no will of its own, selling only {@code offers}. */
    private static Dweller dweller(GameTestHelper helper, BlockPos at, MerchantOffer... offers) {
        AbstractVillager body = helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, at);
        body.getOffers().clear();
        body.getOffers().addAll(List.of(offers));
        return new Dweller(body);
    }

    /** Four iron for a diamond, so often. */
    private static MerchantOffer diamond(int maxUses) {
        return new MerchantOffer(new ItemCost(Items.IRON_INGOT, 4), Optional.empty(), new ItemStack(Items.DIAMOND), 0, maxUses, 2, 0.05F, 0);
    }

    private static TradingCounterBlockEntity counter(GameTestHelper helper, UUID owner) {
        helper.setBlock(COUNTER, ModTrading.TRADING_COUNTER.get().defaultBlockState().setValue(TradingCounterBlock.FACING, Direction.NORTH));
        TradingCounterBlockEntity counter = helper.getBlockEntity(COUNTER, TradingCounterBlockEntity.class);
        counter.setOwner(owner);
        return counter;
    }

    private static Status turn(GameTestHelper helper, TradingCounterBlockEntity counter) {
        counter.work(helper.getLevel(), counter.getBlockPos(), counter.getBlockState());
        return counter.status();
    }

    private static void stand(GameTestHelper helper, Entity who, double x, double z) {
        Vec3 at = helper.absoluteVec(new Vec3(x, 1, z));
        who.snapTo(at.x, at.y, at.z);
    }

    // ---- selling ----

    /** One with no job yet: nothing to tick, so it does not ask for a tick; once they have a trade it does. */
    private static void noTrades(GameTestHelper helper) {
        Dweller keeper = dweller(helper, FAR);
        house(helper, CELL, keeper);
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        check(helper, turn(helper, counter) == Status.NO_TRADES && counter.view().house() && counter.view().offers().isEmpty()
                && counter.view().statusOf() == Status.NO_TRADES, "with nothing to sell: " + counter.status());
        keeper.body().getOffers().add(diamond(3));
        check(helper, turn(helper, counter) == Status.NOTHING_TICKED && counter.view().offers().size() == 1, "with a job: " + counter.status());
        helper.succeed();
    }

    /** Not called for nothing; paid, called and waited for with the payment untouched; at the counter, one trade a turn. */
    private static void comes(GameTestHelper helper) {
        Dweller keeper = dweller(helper, FAR, diamond(3), diamond(3));
        house(helper, CELL, keeper);
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        check(helper, turn(helper, counter) == Status.NOTHING_TICKED && counter.view().offers().size() == 2, "theirs, wherever they are: " + counter.status());
        counter.toggle(1);
        check(helper, turn(helper, counter) == Status.NO_PAYMENT && keeper.called == 0, "not called while nothing is paid: " + counter.status());
        counter.setItem(0, new ItemStack(Items.IRON_INGOT, 16));
        check(helper, turn(helper, counter) == Status.COMING && keeper.called == 1 && helper.absolutePos(CELL).equals(keeper.to),
                "paid: called to the place behind it: " + counter.status());
        check(helper, countIn(counter, Items.IRON_INGOT) == 16 && countIn(counter, Items.DIAMOND) == 0, "nothing sold before they are there");
        stand(helper, keeper.body, CELL.getX() + 0.5, CELL.getZ() + 2.5);
        check(helper, turn(helper, counter) == Status.COMING, "two blocks off is not there");
        stand(helper, keeper.body, CELL.getX() + 0.5, CELL.getZ() + 1.4);
        check(helper, turn(helper, counter) == Status.TRADING, "beside the place is: " + counter.status());
        check(helper, countIn(counter, Items.IRON_INGOT) == 12 && countIn(counter, Items.DIAMOND) == 1 && keeper.sold == 1
                && keeper.body.getOffers().get(1).getUses() == 1 && keeper.body.getOffers().get(0).getUses() == 0, "one trade, the ticked one, its use counted once");
        check(helper, keeper.called == 3, "and called on, to stay: " + keeper.called);
        turn(helper, counter);
        turn(helper, counter);
        check(helper, turn(helper, counter) == Status.RESTOCKING && countIn(counter, Items.DIAMOND) == 3 && countIn(counter, Items.IRON_INGOT) == 4,
                "sold out: waits for new stock: " + counter.status());
        int called = keeper.called;
        turn(helper, counter);
        check(helper, keeper.called == called, "nor called while it is sold out");
        check(helper, counter.view().restocksIn() == 600, "in ten minutes: " + counter.view().restocksIn());
        helper.succeed();
    }

    /** A chest in the place behind it, open: asking the claims, in its turn and for the re-roll, does not shut it. */
    private static void chestBehind(GameTestHelper helper) {
        Dweller keeper = dweller(helper, FAR, diamond(3));
        keeper.redraws = Shopkeeper.Redraw.MAY;
        house(helper, CELL, keeper);
        helper.setBlock(CELL, Blocks.CHEST);
        var chest = helper.getBlockEntity(CELL, net.minecraft.world.level.block.entity.ChestBlockEntity.class);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 5));
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        check(helper, turn(helper, counter) == Status.NOTHING_TICKED, "the counter works: " + counter.status());
        check(helper, !chest.isRemoved() && helper.getLevel().getBlockEntity(helper.absolutePos(CELL)) == chest, "the chest is the same one: whoever looks in goes on");
        check(helper, counter.reroll(MockPlayers.inLevel(helper, GameType.SURVIVAL)) && keeper.drawn == 1, "their trades are drawn anew");
        check(helper, !chest.isRemoved() && helper.getLevel().getBlockEntity(helper.absolutePos(CELL)) == chest, "and the chest is the same one still");
        helper.succeed();
    }

    /** Called and not come for a minute, it says that they cannot; there at last, they sell. */
    private static void cannotCome(GameTestHelper helper) {
        Dweller keeper = dweller(helper, FAR, diamond(3));
        house(helper, CELL, keeper);
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        turn(helper, counter);
        counter.toggle(0);
        counter.setItem(0, new ItemStack(Items.IRON_INGOT, 4));
        helper.runAtTickTime(TradingCounterBlockEntity.LONG_WAY - 100, () -> check(helper, counter.status() == Status.COMING, "still on the way: " + counter.status()));
        helper.runAtTickTime(TradingCounterBlockEntity.LONG_WAY + 60, () -> {
            check(helper, counter.status() == Status.CANNOT_COME && countIn(counter, Items.IRON_INGOT) == 4, "a minute on: " + counter.status());
            stand(helper, keeper.body, CELL.getX() + 0.5, CELL.getZ() + 0.5);
            check(helper, turn(helper, counter) == Status.TRADING, "there after all: " + counter.status());
            helper.succeed();
        });
    }

    /** No one lives there, the house is none, they are upset with its owner alone, a player trades with them: none sells, each says so. */
    private static void saysWhy(GameTestHelper helper) {
        UUID owner = UUID.randomUUID();
        Dweller keeper = dweller(helper, CELL, diamond(8));
        TradingCounterBlockEntity counter = counter(helper, owner);
        check(helper, turn(helper, counter) == Status.NO_VILLAGER, "in no house, a trader behind it is not its business: " + counter.status());
        counter.createMenu(0, MockPlayers.inLevel(helper, GameType.SURVIVAL).getInventory(), MockPlayers.inLevel(helper, GameType.SURVIVAL));
        house(helper, CELL, null);
        check(helper, turn(helper, counter) == Status.NOBODY_HOME && counter.view().house() && counter.view().villager().isEmpty(), "nobody lives there: " + counter.status());
        counter.createMenu(0, MockPlayers.inLevel(helper, GameType.SURVIVAL).getInventory(), MockPlayers.inLevel(helper, GameType.SURVIVAL));
        house(helper, CELL, keeper);
        turn(helper, counter);
        counter.toggle(0);
        counter.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        keeper.amiss = true;
        check(helper, turn(helper, counter) == Status.HOUSE_AMISS, "its house none any more: " + counter.status());
        keeper.amiss = false;
        keeper.upsetWith = owner;
        check(helper, turn(helper, counter) == Status.UPSET, "upset with its owner: " + counter.status());
        keeper.upsetWith = UUID.randomUUID();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        keeper.body.setTradingPlayer(player);
        check(helper, turn(helper, counter) == Status.DEALING, "a player trades with them: " + counter.status());
        keeper.body.setTradingPlayer(null);
        helper.setBlock(COUNTER.west(), Blocks.REDSTONE_BLOCK);
        check(helper, turn(helper, counter) == Status.HELD, "held by redstone: " + counter.status());
        helper.setBlock(COUNTER.west(), Blocks.AIR);
        check(helper, countIn(counter, Items.IRON_INGOT) == 64 && keeper.called == 0, "nothing sold, nobody called");
        check(helper, turn(helper, counter) == Status.TRADING, "upset with another, they sell: " + counter.status());
        keeper.body.discard();
        check(helper, turn(helper, counter) == Status.NOBODY_HOME && counter.ticked().equals(List.of(0)), "gone: nobody there, the ticks kept: " + counter.status());
        helper.succeed();
    }

    /**
     * A villager who steps into the place behind it does not wipe the ticks of whoever lives there; with none ticked it is
     * the villager's, and stays so while they are there. A counter in no house is as it was.
     */
    private static void villagerPasses(GameTestHelper helper) {
        Dweller keeper = dweller(helper, FAR, diamond(3));
        house(helper, CELL, keeper);
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        turn(helper, counter);
        counter.toggle(0);
        Villager v = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CELL);
        v.setVillagerData(v.getVillagerData().withProfession(helper.getLevel().registryAccess(), VillagerProfession.ARMORER).withLevel(1));
        v.getOffers().clear();
        v.getOffers().add(new MerchantOffer(new ItemCost(Items.EMERALD, 2), Optional.empty(), new ItemStack(Items.BREAD, 3), 0, 4, 2, 0.05F, 0));
        check(helper, turn(helper, counter) == Status.NO_PAYMENT && counter.ticked().equals(List.of(0)) && counter.view().house(), "a villager passes, the ticks stay");
        counter.toggle(0);
        check(helper, turn(helper, counter) == Status.NOTHING_TICKED && !counter.view().house() && counter.view().level() == 1, "with none ticked it is the villager's");
        counter.toggle(0);
        counter.setItem(0, new ItemStack(Items.EMERALD, 2));
        check(helper, turn(helper, counter) == Status.TRADING && countIn(counter, Items.BREAD) == 3 && keeper.called == 0, "who sells from there as ever: " + counter.status());
        v.discard();
        check(helper, turn(helper, counter) == Status.NOTHING_TICKED && counter.view().house(), "gone, the house's owner minds it, with nothing ticked");
        helper.succeed();
    }

    // ---- moving in ----

    /**
     * One in a Mob Bottle, clicked on the counter: not let out where there is no house, nor where somebody lives; else out
     * behind it, and at home. An empty bottle takes them back by its own rules, and only from the counter.
     */
    private static void bottles(GameTestHelper helper) {
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        stand(helper, player, 0.5, 0.5);
        Dweller template = dweller(helper, FAR, diamond(5));
        ItemStack bottle = MobBottleItem.filled(template.body);
        template.body.discard();
        click(helper, player, bottle.copy());
        check(helper, traders(helper) == 0 && MobBottleItem.captured(player.getMainHandItem()) == EntityTypes.WANDERING_TRADER, "in no house nobody is let out");
        house(helper, CELL, null);
        click(helper, player, bottle.copy());
        check(helper, traders(helper) == 1 && MobBottleItem.captured(player.getMainHandItem()) == null, "in an empty one they are");
        check(helper, turn(helper, counter) == Status.NOTHING_TICKED && counter.view().house() && counter.view().offers().get(0).getResult().is(Items.DIAMOND),
                "and live there, at once: " + counter.status());
        click(helper, player, bottle.copy());
        check(helper, traders(helper) == 1 && MobBottleItem.captured(player.getMainHandItem()) == EntityTypes.WANDERING_TRADER, "a second is not let out");
        ItemStack villager = MobBottleItem.filled(EntityTypes.VILLAGER);
        click(helper, player, villager);
        check(helper, helper.getEntities(EntityTypes.VILLAGER).isEmpty(), "nor a villager, where somebody minds it");

        Entity there = helper.getEntities(EntityTypes.WANDERING_TRADER).getFirst();
        ((AbstractVillager) there).setHealth(1.0F);
        stand(helper, there, FAR.getX() + 0.5, FAR.getZ() + 0.5);
        click(helper, player, new ItemStack(ModItems.MOB_BOTTLE.get()));
        check(helper, traders(helper) == 1, "away from the counter, an empty bottle does not reach them");
        stand(helper, there, CELL.getX() + 0.5, CELL.getZ() + 0.5);
        ((AbstractVillager) there).setHealth(((AbstractVillager) there).getMaxHealth());
        click(helper, player, new ItemStack(ModItems.MOB_BOTTLE.get()));
        check(helper, traders(helper) == 1, "nor at full health: the bottle's own rule");
        ((AbstractVillager) there).setHealth(1.0F);
        click(helper, player, new ItemStack(ModItems.MOB_BOTTLE.get()));
        check(helper, traders(helper) == 0, "at the counter, weak, it takes them back");
        helper.succeed();
    }

    private static int traders(GameTestHelper helper) {
        return helper.getEntities(EntityTypes.WANDERING_TRADER).size();
    }

    /** {@code stack} in hand, clicked on the counter, as one press by itself. */
    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack stack) {
        BlockPos at = helper.absolutePos(COUNTER);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).relative(Direction.UP, 0.5), Direction.UP, at, false));
    }

    // ---- its screen ----

    /** What its screen is sent: a house's, with no level, and the same after the wire; the re-roll's button does nothing there. */
    private static void shown(GameTestHelper helper) {
        Dweller keeper = dweller(helper, FAR, diamond(3));
        house(helper, CELL, keeper);
        keeper.restocksIn = 1181;
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        turn(helper, counter);
        counter.toggle(0);
        MerchantOffer was = keeper.body.getOffers().get(0);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        new TradingCounterMenu(0, player.getInventory(), counter, counter).clickMenuButton(player, TradingCounterMenu.BUTTON_REROLL);
        check(helper, keeper.body.getOffers().get(0) == was && counter.ticked().equals(List.of(0)), "nothing drawn again");
        TradingCounterView view = counter.view();
        check(helper, view.house() && view.level() == 0 && view.restocksIn() == 60 && view.prices().equals(List.of(4))
                && view.villager().isPresent() && view.rerollOf() == Reroll.NONE && view.hint().isEmpty(), "a house's: " + view.fingerprint());
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        TradingCounterView.STREAM_CODEC.encode(wire, view);
        TradingCounterView read = TradingCounterView.STREAM_CODEC.decode(wire);
        check(helper, read.fingerprint().equals(view.fingerprint()) && wire.readableBytes() == 0, "as sent, so read");
        wire.release();
        helper.succeed();
    }

    /**
     * One never traded with: the button is there and draws their trades again, the ticks gone with the old ones; once each half
     * second at most, not while a player trades with them, not by a stranger to the land, wherever they stand themselves. Once
     * traded with it stays as it is and says so, of them and not of a villager; so does one with nothing to sell.
     */
    private static void rerolled(GameTestHelper helper) {
        ServerPlayer owner = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        ServerPlayer stranger = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        stand(helper, owner, 3.5, 0.5);
        stand(helper, stranger, 3.5, 0.5);
        Dweller keeper = dweller(helper, FAR, diamond(7), diamond(8));
        keeper.redraws = Shopkeeper.Redraw.MAY;
        house(helper, CELL, keeper);
        TradingCounterBlockEntity counter = counter(helper, owner.getUUID());
        turn(helper, counter);
        counter.toggle(1);
        check(helper, counter.view().rerollOf() == Reroll.OK, "never traded with: " + counter.view().rerollOf());
        keeper.body.setTradingPlayer(stranger);
        check(helper, counter.view().rerollOf() == Reroll.BUSY, "a player trades with them: " + counter.view().rerollOf());
        reroll(counter, owner);
        keeper.body.setTradingPlayer(null);
        BlockTests.underClaim(owner.getUUID(), () -> reroll(counter, stranger));
        check(helper, keeper.drawn == 0 && counter.ticked().equals(List.of(1)), "not then, nor by a stranger: drawn " + keeper.drawn);
        BlockTests.underClaim(owner.getUUID(), () -> reroll(counter, owner));
        reroll(counter, owner);
        check(helper, keeper.drawn == 1 && counter.ticked().isEmpty() && counter.status() == Status.NOTHING_TICKED, "drawn again, once, and nothing ticked: "
                + keeper.drawn + " " + counter.status());
        check(helper, counter.view().offers().size() == 1 && counter.view().offers().get(0).getMaxUses() == 1, "the screen shows the new ones");
        helper.runAfterDelay(TradingCounterBlockEntity.REROLL_PAUSE, () -> {
            keeper.redraws = Shopkeeper.Redraw.TRADED;
            check(helper, counter.view().rerollOf() == Reroll.TRADED, "traded with: " + counter.view().rerollOf());
            reroll(counter, owner);
            check(helper, keeper.drawn == 1, "their trades stay as they are");
            keeper.redraws = Shopkeeper.Redraw.MAY;
            reroll(counter, owner);
            check(helper, keeper.drawn == 2, "half a second on, another click draws again");
            keeper.body.getOffers().clear();
            check(helper, counter.view().rerollOf() == Reroll.NO_PROFESSION, "with nothing to sell: " + counter.view().rerollOf());
            for (Reroll why : List.of(Reroll.OK, Reroll.NO_PROFESSION, Reroll.TRADED, Reroll.BUSY)) {
                check(helper, !why.text(true).equals(why.text(false)) && Language.getInstance().has(((TranslatableContents) why.text(true).getContents()).getKey()),
                        "said of a dweller, in words of its own: " + why);
            }
            helper.succeed();
        });
    }

    private static void reroll(TradingCounterBlockEntity counter, ServerPlayer player) {
        new TradingCounterMenu(0, player.getInventory(), counter, counter).clickMenuButton(player, TradingCounterMenu.BUTTON_REROLL);
    }

    /**
     * An add-on's words for the place, where one of its own would be wanted: in no house instead of a villager's, with neither a
     * villager's button nor its box; by whoever lives there with nothing to sell; never once there are trades, nor for a villager.
     * Asked again as the screen is opened, and every few seconds.
     */
    private static void hinted(GameTestHelper helper) {
        TradingCounterBlockEntity counter = counter(helper, UUID.randomUUID());
        check(helper, turn(helper, counter) == Status.NO_VILLAGER && counter.view().hint().isEmpty() && !counter.view().house()
                && counter.view().rerollOf() == Reroll.NO_VILLAGER, "with nothing said it is a villager's: " + counter.view().fingerprint());
        registerHouses();
        BlockPos at = helper.absolutePos(CELL);
        Component words = Component.literal("a house for one of ours");
        HINTS.put(at, words);
        AfterTest.undo(helper, () -> HINTS.remove(at));
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        counter.createMenu(0, player.getInventory(), player);
        check(helper, turn(helper, counter) == Status.NO_HOUSE, "no house: " + counter.status());
        TradingCounterView view = counter.view();
        check(helper, view.hint().equals(Optional.of(words)) && view.house() && view.rerollOf() == Reroll.NONE && view.villager().isEmpty(),
                "in the add-on's words: " + view.fingerprint());
        RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        TradingCounterView.STREAM_CODEC.encode(wire, view);
        check(helper, TradingCounterView.STREAM_CODEC.decode(wire).fingerprint().equals(view.fingerprint()) && wire.readableBytes() == 0, "as sent, so read");
        wire.release();

        Villager v = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, CELL);
        check(helper, turn(helper, counter) == Status.NOT_A_TRADER && counter.view().hint().isEmpty() && !counter.view().house(), "a villager there is a villager: "
                + counter.status());
        v.discard();

        Dweller keeper = dweller(helper, FAR);
        house(helper, CELL, keeper);
        counter.createMenu(0, player.getInventory(), player);
        turn(helper, counter);
        check(helper, counter.view().hint().equals(Optional.of(words)) && counter.view().villager().isPresent(), "of one with nothing to sell: " + counter.view().fingerprint());
        keeper.body.getOffers().add(diamond(3));
        check(helper, counter.view().hint().isEmpty() && counter.view().offers().size() == 1, "with trades there is nothing to say");
        keeper.body.getOffers().clear();
        HINTS.remove(at);
        helper.runAfterDelay(105, () -> {
            check(helper, counter.view().hint().isEmpty(), "asked again after a while");
            helper.succeed();
        });
    }

    private ShopkeeperTests() {}
}
