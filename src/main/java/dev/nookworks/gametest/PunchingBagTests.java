package dev.nookworks.gametest;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.google.gson.JsonParser;
import dev.nookworks.block.LaserBlock;
import dev.nookworks.punchingbag.BagLeather;
import dev.nookworks.punchingbag.BagNumbers;
import dev.nookworks.punchingbag.BagSwing;
import dev.nookworks.punchingbag.Blows;
import dev.nookworks.punchingbag.PunchingBagEntity;
import dev.nookworks.punchingbag.PunchingBagItem;
import dev.nookworks.registry.ModEntities;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import dev.nookworks.port.storage.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ScaffoldingBlock;
import dev.nookworks.port.storage.TagValueInput;
import dev.nookworks.port.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jspecify.annotations.Nullable;
import dev.nookworks.port.core.EntityClicks;
import dev.nookworks.port.core.ColorItems;
import dev.nookworks.port.storage.ValueIO;
import dev.nookworks.port.storage.Nbt;

/**
 * The Punching Bag (the user, 2026-12-25: 「サンドバッグも入れていい。 直していい、色は4色でいい。」): stood up, hung, struck by
 * everything, dressed, dyed and taken down - and let be by mobs, water, rods and time.
 */
final class PunchingBagTests {
    private static final Vec3 AT_ITS_HEAD = new Vec3(0.0, 1.7, 0.3);
    private static final Vec3 AT_ITS_CHEST = new Vec3(0.0, 0.9, 0.3);

    private PunchingBagTests() {}

    static void register() {
        test("a_punching_bag_stands_on_a_block_or_hangs_under_one", PunchingBagTests::setUpEitherWay);
        test("a_punching_bag_goes_only_where_there_is_room", PunchingBagTests::room);
        test("a_punching_bag_takes_every_blow_and_never_breaks", PunchingBagTests::everyBlow);
        test("a_punching_bag_tells_what_struck_it_and_which_way", PunchingBagTests::kinds);
        test("a_punching_bags_armor_counts_and_does_not_wear_out", PunchingBagTests::armor);
        test("a_punching_bag_is_dressed_by_hand", PunchingBagTests::dressed);
        test("a_punching_bag_comes_down_by_either_button_with_all_it_wears", PunchingBagTests::takenDown);
        test("a_punching_bag_taken_down_loses_nothing_with_a_full_inventory", PunchingBagTests::fullInventory);
        test("a_punching_bag_held_on_is_one_click", 100, PunchingBagTests::heldOn);
        test("a_punching_bag_is_dyed_by_hand_and_on_the_table", PunchingBagTests::dyed);
        test("mobs_pay_a_punching_bag_no_heed", PunchingBagTests::mobs);
        test("a_punching_bag_stays_where_it_was_put", 100, PunchingBagTests::staysPut);
        test("a_hanging_punching_bag_comes_down_with_its_ceiling", 100, PunchingBagTests::ceilingGone);
        test("a_punching_bag_is_saved_with_all_it_wears", PunchingBagTests::saved);
        test("a_punching_bag_is_worked_only_by_those_who_may_build", PunchingBagTests::mayWork);
        test("no_potion_stays_on_a_punching_bag", PunchingBagTests::potions);
        test("the_laser_stands_by_for_a_punching_bag", 100, PunchingBagTests::laser);
        test("a_punching_bag_swings_away_and_comes_to_rest", PunchingBagTests::swing);
        test("a_punching_bags_numbers_are_short", PunchingBagTests::numbers);
        test("a_punching_bag_in_the_hand_has_an_underside", PunchingBagTests::underside);
        test("a_punching_bag_tells_each_blow_once", PunchingBagTests::toldOnce);
        test("a_punching_bag_keeps_no_list_of_its_blows", PunchingBagTests::noList);
        test("a_punching_bag_set_up_with_the_button_held_on_is_one", 200, PunchingBagTests::setUpHeldOn);
        test("a_press_held_on_over_a_punching_bag_is_the_same_one", 200, PunchingBagTests::heldOnOver);
        test("a_punching_bag_hangs_from_a_scaffold", 100, PunchingBagTests::scaffold);
        test("a_punching_bags_weak_point_is_found_by_addons_under_its_name", PunchingBagTests::addOnsName);
    }

    /** {@code player} sets {@code stack} up on {@code face} of the block at {@code on} (in the level), and what comes of it. */
    static @Nullable PunchingBagEntity setUp(ServerPlayer player, ItemStack stack, BlockPos on, Direction face) {
        ServerLevel level = player.serverLevel();
        AABB there = new AABB(on.relative(face)).expandTowards(0.0, face == Direction.DOWN ? -5.0 : 0.0, 0.0);
        List<PunchingBagEntity> before = level.getEntitiesOfClass(PunchingBagEntity.class, there);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        Vec3 clicked = Vec3.atCenterOf(on).relative(face, 0.5);
        player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(clicked, face, on, false));
        return level.getEntitiesOfClass(PunchingBagEntity.class, there).stream().filter(bag -> !before.contains(bag)).findFirst().orElse(null);
    }

    /** One standing on a floor of its own in the middle of the plot, struck by nothing yet. */
    private static PunchingBagEntity stood(GameTestHelper helper, BagLeather leather) {
        BlockPos floor = new BlockPos(3, 1, 3);
        helper.setBlock(floor, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper);
        PunchingBagEntity bag = setUp(player, PunchingBagItem.of(leather), helper.absolutePos(floor), Direction.UP);
        check(helper, bag != null && bag.leather() == leather && !bag.hanging(), "it stands there: " + bag);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return bag;
    }

    private static boolean said(List<Component> said, String key) {
        return said.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents words && words.getKey().equals(key));
    }

    private static List<ItemStack> lying(GameTestHelper helper, Entity where) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, where.getBoundingBox().inflate(3.0)).stream().map(ItemEntity::getItem).toList();
    }

    private static int held(Player player, Item item) {
        return player.getInventory().countItem(item);
    }

    // ---- set up

    private static void setUpEitherWay(GameTestHelper helper) {
        List<Component> said = new ArrayList<>();
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        BlockPos floor = new BlockPos(2, 1, 2);
        BlockPos ceiling = new BlockPos(5, 6, 5);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(ceiling, Blocks.STONE);
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.STONE);
        player.setYRot(100.0F);
        ItemStack two = PunchingBagItem.of(BagLeather.WHITE);
        two.setCount(2);
        two.set(DataComponents.CUSTOM_NAME, Component.literal("Slugger"));
        PunchingBagEntity standing = setUp(player, two, helper.absolutePos(floor), Direction.UP);
        check(helper, standing != null && two.getCount() == 1, "stood up, one used: " + standing + ", " + two);
        Vec3 foot = Vec3.atBottomCenterOf(helper.absolutePos(floor.above()));
        check(helper, standing.position().distanceTo(foot) < 0.01 && !standing.hanging() && standing.leather() == BagLeather.WHITE
                && standing.getCustomName() != null && standing.getCustomName().getString().equals("Slugger"),
                "on the middle of the block, white, with its name: " + standing.position() + " " + standing.leather() + " " + standing.getCustomName());
        check(helper, Math.abs(Mth.wrapDegrees(standing.getYRot() - (100.0F - 180.0F))) <= 11.25F && Math.abs(standing.getYRot() / 22.5F % 1.0F) < 0.001F,
                "facing them, in one of sixteen ways: " + standing.getYRot());
        check(helper, said(said, "message.nookworks.punching_bag.placed"), "told how to take it down: " + said);
        PunchingBagEntity hung = setUp(player, two, helper.absolutePos(ceiling), Direction.DOWN);
        check(helper, hung != null && hung.hanging() && two.isEmpty(), "hung from the underside of a block: " + hung);
        double under = helper.absolutePos(ceiling).getY() - (hung.getY() + hung.getBbHeight());
        double over = hung.getY() - helper.absolutePos(new BlockPos(5, 2, 5)).getY();
        check(helper, under >= 0.3 && under <= 2.5 && Math.abs(over - 0.25) < 0.01, "low over the floor, on a chain of " + under + ": " + over);
        // five blocks over the floor, its chain is as long as it gets and no longer
        BlockPos high = new BlockPos(1, 7, 6);
        helper.setBlock(high, Blocks.STONE);
        helper.setBlock(new BlockPos(1, 1, 6), Blocks.STONE);
        PunchingBagEntity farUp = setUp(player, PunchingBagItem.of(BagLeather.BLACK), helper.absolutePos(high), Direction.DOWN);
        double longest = farUp == null ? 0.0 : helper.absolutePos(high).getY() - (farUp.getY() + farUp.getBbHeight());
        check(helper, Math.abs(longest - 2.5) < 0.01, "from a high ceiling the longest chain at most: " + longest);
        helper.runAfterDelay(25, () -> {
            check(helper, standing.isAlive() && standing.position().distanceTo(foot) < 0.01 && hung.isAlive() && farUp.isAlive()
                    && Math.abs(helper.absolutePos(ceiling).getY() - (hung.getY() + hung.getBbHeight()) - under) < 0.01,
                    "all where they were put: " + standing.position() + " " + hung.position() + " " + farUp);
            helper.succeed();
        });
    }

    private static void room(GameTestHelper helper) {
        List<Component> said = new ArrayList<>();
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        BlockPos floor = new BlockPos(3, 1, 3);
        BlockPos over = floor.above(2);
        helper.setBlock(floor, Blocks.STONE);
        helper.setBlock(over, Blocks.STONE);
        ItemStack bag = PunchingBagItem.of(BagLeather.GREEN);
        check(helper, setUp(player, bag, helper.absolutePos(floor), Direction.UP) == null && bag.getCount() == 1
                && said(said, "message.nookworks.punching_bag.no_room"), "one block high: no room, none used, told so: " + bag + said);
        helper.setBlock(over, Blocks.AIR);
        helper.setBlock(over.above(), Blocks.STONE);
        said.clear();
        check(helper, setUp(player, bag, helper.absolutePos(over.above()), Direction.DOWN) == null && bag.getCount() == 1
                && said(said, "message.nookworks.punching_bag.no_room"), "two high: too low to hang one from: " + bag + said);
        var cow = helper.spawnWithNoFreeWill(EntityType.COW, floor.above());
        check(helper, setUp(player, bag, helper.absolutePos(floor), Direction.UP) == null && bag.getCount() == 1, "a cow stands there: " + bag);
        cow.discard();
        helper.spawnItem(Items.STICK, floor.above());
        ServerPlayer spectator = MockPlayers.inLevel(helper, GameType.SPECTATOR);
        spectator.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(floor.above())));
        PunchingBagEntity stood = setUp(player, bag, helper.absolutePos(floor), Direction.UP);
        check(helper, stood != null && bag.isEmpty(), "two high is enough to stand in, a stick on the floor and a spectator there or not: " + stood);
        check(helper, setUp(player, PunchingBagItem.of(BagLeather.GREEN), helper.absolutePos(floor), Direction.UP) == null, "a second one does not go into the first");
        helper.succeed();
    }

    // ---- struck

    private static void everyBlow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        DamageSources sources = level.damageSources();
        check(helper, bag.blows().blows().isEmpty(), "nothing told before it is struck");
        for (int i = 0; i < 3; i++) {
            check(helper, bag.hurt(sources.playerAttack(player), 1000.0F), "a blow lands");
        }
        List<Blows.Blow> told = bag.blows().blows();
        check(helper, told.size() == 3 && told.stream().allMatch(blow -> blow.damage() == 1000.0F), "three in one tick, all told whole: " + told);
        check(helper, bag.isAlive() && bag.getHealth() == bag.getMaxHealth(), "and it stands, whole: " + bag.getHealth());
        // what nobody deals keeps the game's own pace: a cactus does not count twenty times a second
        bag.invulnerableTime = 0;
        int before = bag.blows().blows().size();
        bag.hurt(sources.cactus(), 1.0F);
        bag.hurt(sources.cactus(), 1.0F);
        check(helper, bag.blows().blows().size() == before + 1, "two pricks of a cactus in a tick are one: " + bag.blows());
        // a weapon of an add-on's that nothing withstands is a blow like others; /kill and the void are not
        bag.hurt(new DamageSource(sources.genericKill().typeHolder(), player), Float.MAX_VALUE);
        check(helper, bag.isAlive() && bag.getHealth() == bag.getMaxHealth(), "it withstands a weapon that kills whatever it strikes");
        for (int i = 0; i < 60; i++) {
            bag.hurt(sources.playerAttack(player), 1.0F);
        }
        check(helper, bag.blows().blows().size() <= 32 && bag.isAlive(), "more in a tick than are told: " + bag.blows().blows().size());
        bag.hurt(sources.fellOutOfWorld(), 4.0F);
        check(helper, bag.isRemoved(), "the void takes it");
        helper.succeed();
    }

    private static void kinds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(1024.0);
        DamageSources sources = level.damageSources();
        Vec3 west = bag.position().add(-1.5, 0.0, 0.0);
        player.moveTo(west.x, west.y, west.z);
        player.setOnGround(true);
        player.attack(bag);
        Blows.Blow plain = last(bag);
        check(helper, plain.kind() == Blows.Kind.PLAIN && Math.abs(plain.way()) < 0.05F, "a fist from the west: plain, pushed to the east: " + plain);
        player.setOnGround(false);
        player.fallDistance = 1.0F;
        player.attack(bag);
        Blows.Blow critical = last(bag);
        check(helper, critical.kind() == Blows.Kind.CRITICAL && Math.abs(critical.damage() - plain.damage() * 1.5F) < 0.01F, "falling: critical, half again: " + critical);
        player.setOnGround(true);
        player.fallDistance = 0.0F;
        player.attack(bag);
        check(helper, last(bag).kind() == Blows.Kind.PLAIN, "and the next one plain again: " + last(bag));
        PunchingBagEntity.weakPoint(bag);
        bag.hurt(sources.playerAttack(player), 5.0F);
        check(helper, last(bag).kind() == Blows.Kind.WEAK_POINT, "an add-on's shot to the head: " + last(bag));
        bag.hurt(sources.playerAttack(player), 5.0F);
        check(helper, last(bag).kind() == Blows.Kind.PLAIN, "said once, it is of one blow: " + last(bag));
        PunchingBagEntity.weakPoint(player); // of anything else: nothing
        Arrow arrow = new Arrow(level, bag.getX(), bag.getY() + 1.0, bag.getZ() - 1.0, new ItemStack(Items.ARROW), null);
        arrow.setDeltaMovement(0.0, 0.0, 1.5);
        bag.hurt(sources.arrow(arrow, player), 4.0F);
        check(helper, last(bag).kind() == Blows.Kind.PLAIN && Math.abs(last(bag).way() - Mth.HALF_PI) < 0.05F, "an arrow flying south pushes south, whoever shot it: " + last(bag));
        Entity anvil = EntityType.FALLING_BLOCK.create(level);
        record Case(DamageSource source, Blows.Kind kind) {}
        for (Case c : List.of(new Case(sources.anvil(anvil), Blows.Kind.OTHER), new Case(sources.arrow(arrow, arrow), Blows.Kind.OTHER), new Case(sources.onFire(), Blows.Kind.FIRE), new Case(sources.lava(), Blows.Kind.FIRE), new Case(sources.lightningBolt(), Blows.Kind.LIGHTNING),
                new Case(sources.explosion(null, null), Blows.Kind.BLAST), new Case(sources.freeze(), Blows.Kind.COLD), new Case(sources.magic(), Blows.Kind.MAGIC),
                new Case(sources.wither(), Blows.Kind.MAGIC), new Case(sources.cactus(), Blows.Kind.OTHER), new Case(sources.indirectMagic(player, player), Blows.Kind.MAGIC))) {
            bag.invulnerableTime = 0;
            bag.hurt(c.source(), 3.0F);
            check(helper, last(bag).kind() == c.kind() && last(bag).damage() == 3.0F, c.source() + " is told as " + c.kind() + ": " + last(bag));
        }
        helper.succeed();
    }

    private static Blows.Blow last(PunchingBagEntity bag) {
        return bag.blows().blows().getLast();
    }

    private static void armor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        DamageSource fist = level.damageSources().playerAttack(player);
        ItemStack helmet = new ItemStack(Items.IRON_HELMET);
        helmet.setDamageValue(7);
        ItemStack mail = new ItemStack(Items.IRON_CHESTPLATE);
        mail.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.THORNS), 3);
        mail.setDamageValue(mail.getMaxDamage() - 1); // one more and it is in pieces
        bag.setItemSlot(EquipmentSlot.HEAD, helmet);
        ItemStack spare = mail.copy();
        bag.setItemSlot(EquipmentSlot.CHEST, spare);
        Mob zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 2, 6));
        zombie.setItemSlot(EquipmentSlot.CHEST, mail.copy());
        for (int i = 0; i < 100; i++) { // Thorns wears it out, two at a time
            EnchantmentHelper.doPostAttackEffects(level, bag, fist);
            EnchantmentHelper.doPostAttackEffects(level, zombie, fist);
        }
        check(helper, zombie.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && spare.isEmpty(), "Thorns broke a zombie's, and this one (the control): " + spare);
        check(helper, wholeAgain(bag), "the bag's is back at once, in the tick it was put on: " + bag.getItemBySlot(EquipmentSlot.CHEST));
        bag.setItemSlot(EquipmentSlot.CHEST, mail);
        // its armour's points come into its attributes as it ticks
        helper.runAfterDelay(2, () -> {
            for (int i = 0; i < 20; i++) {
                bag.hurt(fist, 10.0F);
            }
            check(helper, last(bag).damage() < 9.0F && last(bag).damage() > 0.0F, "iron on its head and chest lessens the blow: " + last(bag));
            check(helper, helmet.getDamageValue() == 7 && mail.getDamageValue() == mail.getMaxDamage() - 1 && !mail.isEmpty(), "and does not wear: " + helmet + mail);
            float lessened = last(bag).damage();
            double points = bag.getAttributeValue(Attributes.ARMOR);
            for (int i = 0; i < 100; i++) {
                EnchantmentHelper.doPostAttackEffects(level, bag, fist);
            }
            bag.hurt(fist, 10.0F);
            check(helper, mail.isEmpty() && wholeAgain(bag) && last(bag).damage() == lessened && bag.getAttributeValue(Attributes.ARMOR) == points,
                    "broken by Thorns it is back at once, and lessens the next blow as before: " + bag.getItemBySlot(EquipmentSlot.CHEST) + last(bag));
            helper.runAfterDelay(2, () -> {
                ItemStack back = bag.getItemBySlot(EquipmentSlot.CHEST);
                bag.hurt(fist, 10.0F);
                check(helper, wholeAgain(bag) && last(bag).damage() == lessened && bag.getAttributeValue(Attributes.ARMOR) == points,
                        "and ticks on, it still counts: " + back + last(bag) + bag.getAttributeValue(Attributes.ARMOR) + " of " + points);
                check(helper, bag.getItemBySlot(EquipmentSlot.HEAD).getDamageValue() == 7, "the helmet too: " + bag.getItemBySlot(EquipmentSlot.HEAD));
                back.setDamageValue(3); // worn a little less now (a mod that mends): that is how it was put on
                helper.runAfterDelay(2, () -> {
                    back.setDamageValue(5);
                    helper.runAfterDelay(2, () -> {
                        check(helper, bag.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 3, "mended it stays mended: " + bag.getItemBySlot(EquipmentSlot.CHEST));
                        helper.succeed();
                    });
                });
            });
        });
    }

    /** Whether the bag has the thorny chestplate on, as worn as it was put on. */
    private static boolean wholeAgain(PunchingBagEntity bag) {
        ItemStack mail = bag.getItemBySlot(EquipmentSlot.CHEST);
        return mail.is(Items.IRON_CHESTPLATE) && mail.getDamageValue() == mail.getMaxDamage() - 1 && !mail.getEnchantments().isEmpty();
    }

    /**
     * As a client counts them, which is told of them in parts: each blow once, over however many tellings - and with
     * arrows sticking in it by the dozen, whose number changes every tick, and is sent along.
     */
    private static void toldOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        DamageSource fist = level.damageSources().playerAttack(MockPlayers.inLevel(helper, GameType.SURVIVAL));
        int[] seen = {0, 0, 0}; // the telling, how many of it, and how many in all
        Runnable look = () -> {
            Blows told = bag.blows();
            seen[2] += told.since(seen[0], seen[1]).size();
            seen[0] = told.number();
            seen[1] = told.blows().size();
        };
        bag.setArrowCount(90);
        for (int t = 1; t <= 24; t++) {
            boolean arrows = t <= 12;
            helper.runAfterDelay(t, () -> {
                if (!arrows) {
                    bag.setArrowCount(0);
                }
                for (int i = 0; i < 5; i++) {
                    bag.hurt(fist, 1.0F);
                    if (i == 2) {
                        look.run();
                    }
                }
                look.run();
                look.run();
            });
        }
        helper.runAfterDelay(26, () -> {
            check(helper, seen[2] == 24 * 5, "each of " + 24 * 5 + " blows seen once: " + seen[2]);
            helper.succeed();
        });
    }

    private static void noList(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        LivingEntity pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(5, 2, 5));
        DamageSource fist = level.damageSources().playerAttack(MockPlayers.inLevel(helper, GameType.SURVIVAL));
        for (LivingEntity struck : List.of(pig, bag)) {
            struck.hurt(fist, 1.0F);
            String last = struck.getCombatTracker().getDeathMessage().getContents() instanceof TranslatableContents words ? words.getKey() : "?";
            check(helper, last.equals(struck == pig ? "death.attack.player" : "death.attack.generic"), "what struck " + struck + " last, as the game keeps it: " + last);
        }
        helper.succeed();
    }

    // ---- by hand

    private static InteractionResult use(ServerPlayer player, PunchingBagEntity bag, ItemStack held, Vec3 where) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        return EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, where);
    }

    private static void dressed(GameTestHelper helper) {
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        // a new player for each click: one's second click so soon would be a button held on
        ServerPlayer one = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        check(helper, use(one, bag, new ItemStack(Items.DIAMOND_HELMET), AT_ITS_CHEST).consumesAction() && one.getMainHandItem().isEmpty()
                && bag.getItemBySlot(EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET), "a helmet goes on its head, wherever it is clicked: " + one.getMainHandItem());
        ServerPlayer two = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        use(two, bag, new ItemStack(Items.CARVED_PUMPKIN, 3), AT_ITS_HEAD);
        check(helper, bag.getItemBySlot(EquipmentSlot.HEAD).is(Items.CARVED_PUMPKIN) && two.getMainHandItem().getCount() == 2 && held(two, Items.DIAMOND_HELMET) == 1,
                "a pumpkin takes the helmet's place, which goes to them: " + two.getMainHandItem() + held(two, Items.DIAMOND_HELMET));
        ServerPlayer creative = MockPlayers.inLevel(helper);
        use(creative, bag, new ItemStack(Items.ELYTRA), AT_ITS_CHEST);
        check(helper, bag.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) && creative.getMainHandItem().is(Items.ELYTRA), "an elytra, in creative not used up");
        ServerPlayer three = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        for (Item item : List.of(Items.IRON_BOOTS, Items.DIAMOND_LEGGINGS, Items.SHIELD, Items.IRON_SWORD, Items.STICK, ModItems.PUNCHING_BAG.get())) {
            ItemStack held = new ItemStack(item);
            check(helper, !use(three, bag, held, AT_ITS_CHEST).consumesAction() && held.getCount() == 1, "nothing is done with " + item);
        }
        ServerPlayer four = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        use(four, bag, ItemStack.EMPTY, AT_ITS_CHEST);
        check(helper, four.getMainHandItem().is(Items.ELYTRA) && bag.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && !bag.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                "an empty hand on its chest takes that off: " + four.getMainHandItem());
        ServerPlayer five = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        use(five, bag, ItemStack.EMPTY, AT_ITS_CHEST);
        check(helper, five.getMainHandItem().is(Items.CARVED_PUMPKIN), "nothing on its chest: what is on its head: " + five.getMainHandItem());
        ServerPlayer six = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        check(helper, !use(six, bag, ItemStack.EMPTY, AT_ITS_HEAD).consumesAction() && bag.isAlive(), "bare: an empty hand does nothing, not sneaking");
        // a name tag names it, through the item's own use
        ItemStack tag = new ItemStack(Items.NAME_TAG);
        tag.set(DataComponents.CUSTOM_NAME, Component.literal("Bob"));
        use(six, bag, tag, AT_ITS_CHEST);
        check(helper, bag.getCustomName() != null && bag.getCustomName().getString().equals("Bob") && tag.isEmpty(), "a name tag names it: " + bag.getCustomName());
        helper.succeed();
    }

    private static void takenDown(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (boolean left : List.of(true, false)) {
            PunchingBagEntity bag = stood(helper, BagLeather.BROWN);
            bag.setCustomName(Component.literal("Slugger"));
            ItemStack helmet = new ItemStack(Items.GOLDEN_HELMET);
            helmet.setDamageValue(5);
            bag.setItemSlot(EquipmentSlot.HEAD, helmet);
            bag.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
            ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
            player.moveTo(bag.getX() - 1.5, bag.getY(), bag.getZ());
            Runnable click = left ? () -> player.attack(bag) : () -> EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_CHEST);
            if (left) {
                int told = bag.blows().number();
                click.run();
                check(helper, bag.isAlive() && bag.blows().number() == told + 1, "not sneaking, a fist is a blow (the control)");
            }
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            click.run();
            check(helper, bag.isAlive(), "sneaking with a stick in hand: it stays");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            click.run();
            ItemStack back = player.getInventory().items.stream().filter(stack -> stack.is(ModItems.PUNCHING_BAG.get())).findFirst().orElse(ItemStack.EMPTY);
            check(helper, bag.isRemoved() && back.getCount() == 1 && PunchingBagItem.leather(back) == BagLeather.BROWN && back.has(DataComponents.CUSTOM_NAME)
                    && back.getHoverName().getString().equals("Slugger"), (left ? "left" : "right") + ": sneaking, an empty hand takes it down, brown, named: " + back);
            check(helper, held(player, Items.GOLDEN_HELMET) == 1 && held(player, Items.LEATHER_CHESTPLATE) == 1 && player.getMainHandItem().isEmpty(),
                    "with what it wore, and the hand stays empty: " + player.getInventory().items.stream().filter(stack -> !stack.isEmpty()).toList());
            check(helper, player.getInventory().items.stream().filter(stack -> stack.is(Items.GOLDEN_HELMET)).allMatch(stack -> stack.getDamageValue() == 5),
                    "as worn as it was put on");
            check(helper, lying(helper, bag).isEmpty(), "nothing on the ground: " + lying(helper, bag));
        }
        // stood up again it is the same bag, and in creative none is given for it
        PunchingBagEntity bag = stood(helper, BagLeather.GREEN);
        bag.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
        check(helper, PunchingBagItem.leather(bag.getPickResult()) == BagLeather.GREEN, "picked, it is a green one");
        ServerPlayer creative = MockPlayers.inLevel(helper);
        creative.setShiftKeyDown(true);
        creative.attack(bag);
        check(helper, bag.isRemoved() && held(creative, ModItems.PUNCHING_BAG.get()) == 0 && held(creative, Items.GOLDEN_HELMET) == 1,
                "in creative: gone, and what it wore is theirs: " + held(creative, Items.GOLDEN_HELMET));
        check(helper, level.getEntitiesOfClass(PunchingBagEntity.class, bag.getBoundingBox()).isEmpty(), "nothing of it left");
        helper.succeed();
    }

    private static void fullInventory(GameTestHelper helper) {
        for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            PunchingBagEntity bag = stood(helper, BagLeather.WHITE);
            bag.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            ServerPlayer player = MockPlayers.inLevel(helper, mode);
            player.moveTo(bag.getX() - 1.0, bag.getY(), bag.getZ());
            for (int slot = 1; slot < player.getInventory().items.size(); slot++) {
                player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            player.setShiftKeyDown(true);
            EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_CHEST);
            check(helper, bag.isRemoved(), "taken down in " + mode);
            List<ItemStack> lying = lying(helper, bag);
            long bags = held(player, ModItems.PUNCHING_BAG.get()) + lying.stream().filter(stack -> stack.is(ModItems.PUNCHING_BAG.get())).count();
            long mail = held(player, Items.DIAMOND_CHESTPLATE) + lying.stream().filter(stack -> stack.is(Items.DIAMOND_CHESTPLATE)).count();
            check(helper, bags == (mode == GameType.CREATIVE ? 0 : 1) && mail == 1, "with nowhere to put it, nothing is lost in " + mode + ": " + bags + " bags, "
                    + mail + " chestplates, lying " + lying);
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, bag.getBoundingBox().inflate(3.0)).forEach(Entity::discard);
        }
        helper.succeed();
    }

    private static void heldOn(GameTestHelper helper) {
        BlockPos ceiling = new BlockPos(3, 6, 3);
        helper.setBlock(ceiling, Blocks.STONE);
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        PunchingBagEntity bag = setUp(player, PunchingBagItem.of(BagLeather.BLACK), helper.absolutePos(ceiling), Direction.DOWN);
        check(helper, bag != null && player.getMainHandItem().isEmpty(), "the last one hung, sneaking");
        helper.runAfterDelay(4, () -> {
            EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_CHEST);
            check(helper, bag.isAlive(), "the button still held: it hangs on");
            helper.runAfterDelay(20, () -> {
                player.setShiftKeyDown(false);
                use(player, bag, new ItemStack(Items.IRON_HELMET), AT_ITS_HEAD);
                check(helper, !bag.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "a helmet put on");
                helper.runAfterDelay(4, () -> {
                    EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_HEAD);
                    check(helper, !bag.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "the button still held: it stays on");
                    helper.runAfterDelay(20, () -> {
                        EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_HEAD);
                        check(helper, bag.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && player.getMainHandItem().is(Items.IRON_HELMET), "clicked anew, it comes off");
                        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        player.setShiftKeyDown(true);
                        helper.runAfterDelay(20, () -> {
                            EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_CHEST);
                            check(helper, bag.isRemoved(), "and the bag down");
                            helper.succeed();
                        });
                    });
                });
            });
        });
    }

    /** Set up with more in hand and the button held on: no second one, nor "no room" in the place of how it comes down. */
    private static void setUpHeldOn(GameTestHelper helper) {
        List<Component> said = new ArrayList<>();
        ServerPlayer player = MockPlayers.hearing(helper, GameType.SURVIVAL, said);
        List<BlockPos> floors = Stream.of(new BlockPos(1, 1, 1), new BlockPos(4, 1, 1), new BlockPos(1, 1, 4)).peek(at -> helper.setBlock(at, Blocks.STONE)).map(helper::absolutePos).toList();
        ItemStack three = PunchingBagItem.of(BagLeather.BLACK);
        three.setCount(3);
        check(helper, setUp(player, three, floors.get(0), Direction.UP) != null && three.getCount() == 2, "one set up: " + three);
        helper.runAfterDelay(4, () -> {
            setUp(player, three, floors.get(0), Direction.UP);
            check(helper, three.getCount() == 2 && said(said, "message.nookworks.punching_bag.placed") && !said(said, "message.nookworks.punching_bag.no_room"),
                    "the button held on: it still says how it comes down, not that there is no room: " + said);
            helper.runAfterDelay(4, () -> {
                check(helper, setUp(player, three, floors.get(1), Direction.UP) == null && three.getCount() == 2, "and none is set up beside it: " + three);
                helper.runAfterDelay(20, () -> {
                    check(helper, setUp(player, three, floors.get(1), Direction.UP) != null && three.getCount() == 1, "clicked anew, one is: " + three);
                    helper.runAfterDelay(20, () -> otherHand(helper, player, floors.get(2)));
                });
            });
        });
    }

    /** The button held on from setting one up, over the bag and then the sky, is still that press at the floor beside: no second one, and nothing put on the first. */
    private static void heldOnOver(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<BlockPos> floors = Stream.of(new BlockPos(1, 1, 1), new BlockPos(4, 1, 1)).peek(at -> helper.setBlock(at, Blocks.STONE)).map(helper::absolutePos).toList();
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        ItemStack three = PunchingBagItem.of(BagLeather.BLACK);
        three.setCount(3);
        PunchingBagEntity bag = setUp(player, three, floors.get(0), Direction.UP);
        check(helper, bag != null, "one set up");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_HELMET));
        for (int beat = 1; beat <= 6; beat++) { // as the game clicks: what is under the crosshair, then what is in hand, then the other hand
            boolean over = beat <= 3;
            helper.runAfterDelay(4 * beat, () -> {
                if (over) {
                    EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_CHEST);
                }
                player.gameMode.useItem(player, level, three, InteractionHand.MAIN_HAND);
                if (over) {
                    EntityClicks.interactOn(player, bag, InteractionHand.OFF_HAND, AT_ITS_CHEST);
                }
            });
        }
        helper.runAfterDelay(28, () -> {
            check(helper, bag.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && player.getOffhandItem().is(Items.IRON_HELMET), "the other hand's helmet is not put on it by the same press");
            check(helper, setUp(player, three, floors.get(1), Direction.UP) == null && three.getCount() == 2, "no second one: " + three);
            helper.runAfterDelay(20, () -> {
                check(helper, setUp(player, three, floors.get(1), Direction.UP) != null && three.getCount() == 1, "clicked anew, one is: " + three);
                helper.succeed();
            });
        });
    }

    /** Out of the other hand, sneaking: the empty main hand of the same press does not take it down - nor does one that took it down into a full inventory set it up. */
    private static void otherHand(GameTestHelper helper, ServerPlayer player, BlockPos floor) {
        ServerLevel level = helper.getLevel();
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        ItemStack held = PunchingBagItem.of(BagLeather.WHITE);
        player.setItemInHand(InteractionHand.OFF_HAND, held);
        player.gameMode.useItemOn(player, level, held, InteractionHand.OFF_HAND, new BlockHitResult(Vec3.atCenterOf(floor).relative(Direction.UP, 0.5), Direction.UP, floor, false));
        List<PunchingBagEntity> there = level.getEntitiesOfClass(PunchingBagEntity.class, new AABB(floor.above()));
        check(helper, there.size() == 1 && held.isEmpty(), "set up out of the other hand: " + there);
        PunchingBagEntity bag = there.getFirst();
        helper.runAfterDelay(4, () -> {
            EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_CHEST);
            check(helper, bag.isAlive(), "the button held on: it stays up");
            for (int slot = 1; slot < player.getInventory().items.size(); slot++) {
                player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64));
            }
            helper.runAfterDelay(20, () -> {
                EntityClicks.interactOn(player, bag, InteractionHand.MAIN_HAND, AT_ITS_CHEST);
                ItemStack back = player.getMainHandItem();
                check(helper, bag.isRemoved() && back.is(ModItems.PUNCHING_BAG.get()), "clicked anew it comes down, into the hand where there is room nowhere else: " + back);
                helper.runAfterDelay(4, () -> {
                    check(helper, setUp(player, back, floor, Direction.UP) == null && back.getCount() == 1, "the button held on: it is not set up again");
                    helper.succeed();
                });
            });
        });
    }

    private static void dyed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        record Dye(Item item, BagLeather leather) {}
        for (Dye dye : List.of(new Dye(ColorItems.DYE.brown(), BagLeather.BROWN), new Dye(ColorItems.DYE.white(), BagLeather.WHITE), new Dye(ColorItems.DYE.green(), BagLeather.GREEN),
                new Dye(ColorItems.DYE.black(), BagLeather.BLACK))) {
            ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
            ItemStack held = new ItemStack(dye.item(), 2);
            check(helper, use(player, bag, held, AT_ITS_CHEST).consumesAction() && bag.leather() == dye.leather() && held.getCount() == 1,
                    dye.item() + " dyes it and is used up: " + bag.leather() + held);
            ServerPlayer again = MockPlayers.inLevel(helper, GameType.SURVIVAL);
            check(helper, !use(again, bag, held, AT_ITS_CHEST).consumesAction() && held.getCount() == 1, "already so: none used");
            // on the table: any bag and the dye
            CraftingInput grid = CraftingInput.of(2, 1, List.of(PunchingBagItem.of(dye.leather() == BagLeather.WHITE ? BagLeather.GREEN : BagLeather.WHITE), new ItemStack(dye.item())));
            ItemStack made = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).map(holder -> holder.value().assemble(grid, level.registryAccess())).orElse(ItemStack.EMPTY);
            check(helper, made.is(ModItems.PUNCHING_BAG.get()) && PunchingBagItem.leather(made) == dye.leather(), "crafted with it: " + made);
        }
        check(helper, ItemStack.isSameItemSameComponents(bag.asItem(), new ItemStack(ModItems.PUNCHING_BAG.get())), "dyed back to black it stacks with a new one: " + bag.asItem());
        ItemStack pink = new ItemStack(ColorItems.DYE.pink());
        check(helper, !use(MockPlayers.inLevel(helper, GameType.SURVIVAL), bag, pink, AT_ITS_CHEST).consumesAction() && pink.getCount() == 1 && bag.leather() == BagLeather.BLACK,
                "a pink one does nothing");
        ItemStack l = new ItemStack(Items.LEATHER);
        CraftingInput fresh = CraftingInput.of(3, 3, List.of(l, new ItemStack(Items.CHAIN), l, l, new ItemStack(Items.RED_SAND), l, l, new ItemStack(Items.SMOOTH_STONE_SLAB), l));
        ItemStack made = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, fresh, level).map(holder -> holder.value().assemble(fresh, level.registryAccess())).orElse(ItemStack.EMPTY);
        check(helper, ItemStack.isSameItemSameComponents(made, bag.asItem()), "made of leather, a chain, sand and a slab: " + made);
        helper.succeed();
    }

    // ---- let be

    @SuppressWarnings("unchecked")
    private static void mobs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(5, 2, 5));
        for (var type : List.of(EntityType.ZOMBIE, EntityType.WOLF, EntityType.VINDICATOR, EntityType.IRON_GOLEM, EntityType.ZOGLIN)) {
            Mob mob = helper.spawnWithNoFreeWill(type, new BlockPos(1, 2, 1));
            TargetingConditions fight = TargetingConditions.forCombat().ignoreLineOfSight();
            check(helper, fight.test(mob, pig) && !fight.test(mob, bag), type + " goes for a pig, not for the bag");
            mob.discard();
        }
        // the two that ask questions of their own
        Warden warden = EntityType.WARDEN.create(level);
        warden.setPos(bag.position());
        check(helper, warden.canTargetEntity(pig) && !warden.canTargetEntity(bag), "a Warden hears a pig, not the bag");
        Predicate<LivingEntity> wither;
        try {
            var field = WitherBoss.class.getDeclaredField("LIVING_ENTITY_SELECTOR");
            field.setAccessible(true);
            wither = (Predicate<LivingEntity>) field.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        check(helper, wither.test(pig) && !wither.test(bag), "a Wither shoots at a pig, not at the bag");
        // caught in a Mob Bottle or led on a lead it is not
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        for (Item item : List.of(ModItems.MOB_BOTTLE.get(), Items.LEAD, Items.SADDLE, Items.SHEARS)) {
            use(player, bag, new ItemStack(item), AT_ITS_CHEST);
            check(helper, bag.isAlive() && player.getMainHandItem().is(item), item + " does nothing to it: " + player.getMainHandItem());
        }
        helper.succeed();
    }

    private static void staysPut(GameTestHelper helper) {
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        BlockPos ceiling = new BlockPos(5, 6, 5);
        helper.setBlock(ceiling, Blocks.STONE);
        PunchingBagEntity hung = setUp(MockPlayers.inLevel(helper), PunchingBagItem.of(BagLeather.BLACK), helper.absolutePos(ceiling), Direction.DOWN);
        LivingEntity stand = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(1, 2, 5));
        helper.setBlock(new BlockPos(1, 1, 5), Blocks.STONE);
        var cart = helper.spawn(EntityType.MINECART, new BlockPos(3, 2, 5));
        check(helper, !bag.startRiding(cart) && !bag.isPassenger() && stand.startRiding(cart), "no ride in a cart, which takes an armour stand (the control)");
        stand.stopRiding();
        cart.discard();
        Vec3 was = bag.position();
        Vec3 hungWas = hung.position();
        Vec3 standWas = stand.position();
        for (Entity entity : List.of(bag, hung, stand)) { // as a fishing rod's pull, a blast or a belt would
            entity.setDeltaMovement(0.6, 0.4, 0.3);
        }
        helper.runAfterDelay(20, () -> {
            check(helper, stand.position().distanceTo(standWas) > 0.3, "an armour stand is thrown (the control): " + stand.position().subtract(standWas));
            check(helper, bag.position().distanceTo(was) < 0.01 && hung.position().distanceTo(hungWas) < 0.01, "the bags stay: " + bag.position().subtract(was)
                    + ", " + hung.position().subtract(hungWas));
            bag.move(MoverType.PISTON, new Vec3(0.5, 0.0, 0.0));
            hung.move(MoverType.PISTON, new Vec3(0.5, 0.0, 0.0));
            check(helper, Math.abs(bag.getX() - was.x - 0.5) < 0.05 && hung.position().distanceTo(hungWas) < 0.01, "a piston moves the one that stands, not the one that hangs: "
                    + bag.position().subtract(was) + ", " + hung.position().subtract(hungWas));
            bag.moveTo(was);
            int told = bag.blows().number();
            helper.setBlock(new BlockPos(3, 1, 3), Blocks.AIR);
            helper.runAfterDelay(20, () -> {
                check(helper, bag.getY() < was.y - 0.5 && Math.abs(bag.getX() - was.x) < 0.01 && bag.isAlive() && bag.blows().number() == told,
                        "the ground gone, it goes down with it, unhurt: " + bag.position().subtract(was) + bag.blows());
                helper.succeed();
            });
        });
    }

    private static void ceilingGone(GameTestHelper helper) {
        BlockPos ceiling = new BlockPos(3, 6, 3);
        helper.setBlock(ceiling, Blocks.STONE);
        PunchingBagEntity bag = setUp(MockPlayers.inLevel(helper), PunchingBagItem.of(BagLeather.BROWN), helper.absolutePos(ceiling), Direction.DOWN);
        bag.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        helper.runAfterDelay(25, () -> {
            check(helper, bag.isAlive(), "it hangs on while its ceiling is there (the control)");
            helper.setBlock(ceiling, Blocks.OAK_PLANKS);
            helper.runAfterDelay(12, () -> {
                check(helper, bag.isAlive(), "another block in its place holds it as well");
                helper.setBlock(ceiling, Blocks.AIR);
                helper.runAfterDelay(12, () -> {
                    List<ItemStack> lying = lying(helper, bag);
                    check(helper, bag.isRemoved() && lying.size() == 2 && lying.stream().anyMatch(stack -> stack.is(Items.IRON_HELMET))
                            && lying.stream().anyMatch(stack -> stack.is(ModItems.PUNCHING_BAG.get()) && PunchingBagItem.leather(stack) == BagLeather.BROWN),
                            "with its ceiling gone it falls, with what it wore: " + lying);
                    helper.succeed();
                });
            });
        });
    }

    /** A scaffold is there for what stands on it alone: the bag under one looked up, found nothing over it, and fell. */
    private static void scaffold(GameTestHelper helper) {
        BlockPos ceiling = new BlockPos(3, 6, 3);
        helper.setBlock(ceiling.east().below(), Blocks.STONE);
        helper.setBlock(ceiling.east(), Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE, 0));
        helper.setBlock(ceiling, Blocks.SCAFFOLDING.defaultBlockState().setValue(ScaffoldingBlock.DISTANCE, 1).setValue(ScaffoldingBlock.BOTTOM, true));
        PunchingBagEntity bag = setUp(MockPlayers.inLevel(helper), PunchingBagItem.of(BagLeather.BLACK), helper.absolutePos(ceiling), Direction.DOWN);
        check(helper, bag != null && bag.hanging(), "hung under a scaffold: " + bag);
        helper.runAfterDelay(25, () -> {
            check(helper, helper.getBlockState(ceiling).is(Blocks.SCAFFOLDING) && bag.isAlive(), "it hangs there: " + helper.getBlockState(ceiling) + bag);
            helper.setBlock(ceiling, Blocks.AIR);
            helper.runAfterDelay(12, () -> {
                check(helper, bag.isRemoved(), "until that is gone (the control)");
                helper.succeed();
            });
        });
    }

    private static void saved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PunchingBagEntity bag = stood(helper, BagLeather.GREEN);
        ItemStack helmet = new ItemStack(Items.IRON_HELMET);
        helmet.setDamageValue(12);
        bag.setItemSlot(EquipmentSlot.HEAD, helmet);
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        ValueIO.saveWithoutId(bag, out);
        var tag = out.buildResult();
        check(helper, Nbt.getStringOr(tag, "leather", "?").equals("green") && !Nbt.getBooleanOr(tag, "hanging", true), "saved by name: " + tag);
        bag.discard();
        PunchingBagEntity back = ModEntities.PUNCHING_BAG.get().create(level);
        ValueIO.load(back, TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
        level.addFreshEntity(back);
        helper.runAfterDelay(3, () -> {
            ItemStack worn = back.getItemBySlot(EquipmentSlot.HEAD);
            check(helper, back.leather() == BagLeather.GREEN && !back.hanging() && worn.is(Items.IRON_HELMET) && worn.getDamageValue() == 12,
                    "loaded, green, in a helmet as worn as it was - not mended by the way: " + back.leather() + worn + worn.getDamageValue());
            helper.succeed();
        });
    }

    private static void mayWork(GameTestHelper helper) {
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        bag.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        ServerPlayer guest = MockPlayers.inLevel(helper, GameType.ADVENTURE);
        EntityClicks.interactOn(guest, bag, InteractionHand.MAIN_HAND, AT_ITS_HEAD);
        guest.setShiftKeyDown(true);
        EntityClicks.interactOn(guest, bag, InteractionHand.MAIN_HAND, AT_ITS_HEAD);
        int told = bag.blows().number();
        guest.attack(bag);
        check(helper, bag.isAlive() && !bag.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && guest.getMainHandItem().isEmpty(), "in adventure mode it is neither undressed nor taken down");
        check(helper, bag.blows().number() == told + 1, "but struck: " + bag.blows());
        ServerPlayer stranger = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        stranger.setShiftKeyDown(true);
        Consumer<PlayerInteractEvent.EntityInteract> using = event -> event.setCanceled(event.getEntity() == stranger || event.isCanceled());
        Consumer<AttackEntityEvent> hitting = event -> event.setCanceled(event.getEntity() == stranger || event.isCanceled());
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteract.class, using);
        NeoForge.EVENT_BUS.addListener(AttackEntityEvent.class, hitting);
        try {
            EntityClicks.interactOn(stranger, bag, InteractionHand.MAIN_HAND, AT_ITS_HEAD);
            stranger.attack(bag);
        } finally {
            NeoForge.EVENT_BUS.unregister(using);
            NeoForge.EVENT_BUS.unregister(hitting);
        }
        check(helper, bag.isAlive(), "in another's claim: neither button takes it down");
        stranger.attack(bag);
        check(helper, bag.isRemoved(), "with nobody against it, it does (the control)");
        // nor is one set up there
        BlockPos floor = helper.absolutePos(new BlockPos(3, 1, 3));
        Consumer<BlockEvent.EntityPlaceEvent> placing = event -> event.setCanceled(event.getEntity() == stranger || event.isCanceled());
        ItemStack held = PunchingBagItem.of(BagLeather.BLACK);
        NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, placing);
        try {
            check(helper, setUp(stranger, held, floor, Direction.UP) == null && held.getCount() == 1, "in another's claim none is set up, and none used");
        } finally {
            NeoForge.EVENT_BUS.unregister(placing);
        }
        check(helper, setUp(stranger, held, floor, Direction.UP) != null && held.isEmpty(), "with nobody against it, it is (the control)");
        helper.succeed();
    }

    private static void potions(GameTestHelper helper) {
        PunchingBagEntity bag = stood(helper, BagLeather.BLACK);
        var pig = helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(5, 2, 5));
        for (var effect : List.of(MobEffects.POISON, MobEffects.INVISIBILITY, MobEffects.LEVITATION, MobEffects.GLOWING)) {
            check(helper, pig.addEffect(new MobEffectInstance(effect, 200)) && !bag.addEffect(new MobEffectInstance(effect, 200)) && bag.getActiveEffects().isEmpty(),
                    effect.getRegisteredName() + " stays on a pig, not on the bag");
        }
        check(helper, bag.canBeAffected(new MobEffectInstance(MobEffects.HARM)), "harming does its damage");
        helper.succeed();
    }

    private static void laser(GameTestHelper helper) {
        MachineTests.placeLaser(helper, new BlockPos(0, 1, 3), Direction.EAST);
        BlockPos under = new BlockPos(3, 0, 3);
        helper.setBlock(under, Blocks.STONE);
        PunchingBagEntity bag = setUp(MockPlayers.inLevel(helper), PunchingBagItem.of(BagLeather.BLACK), helper.absolutePos(under), Direction.UP);
        check(helper, bag != null, "the bag stands in the beam's way");
        helper.runAfterDelay(30, () -> {
            check(helper, helper.getBlockState(new BlockPos(0, 1, 3)).getValue(LaserBlock.BEAM) == 0 && bag.blows().number() == 0,
                    "no beam for a punching bag: " + helper.getBlockState(new BlockPos(0, 1, 3)) + bag.blows());
            helper.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(2, 1, 3));
            helper.succeedWhen(() -> check(helper, helper.getBlockState(new BlockPos(0, 1, 3)).getValue(LaserBlock.BEAM) > 0,
                    "a pig in it lights the beam (the control)"));
        });
    }

    // ---- what is drawn

    private static void swing(GameTestHelper helper) {
        for (boolean hanging : List.of(false, true)) {
            float[] farthest = new float[3];
            float[] damages = {1.0F, 10.0F, 1000.0F};
            for (int i = 0; i < damages.length; i++) {
                BagSwing swing = new BagSwing();
                swing.strike(0.0F, damages[i], hanging);
                swing.tick(hanging);
                check(helper, swing.x(1.0F) > 0.0F && Math.abs(swing.z(1.0F)) < 0.01F, "struck to the east it goes east: " + swing.x(1.0F) + ", " + swing.z(1.0F));
                for (int t = 0; t < 400; t++) {
                    farthest[i] = Math.max(farthest[i], swing.lean());
                    swing.tick(hanging);
                }
                check(helper, swing.lean() < 0.1F, "and is still in the end: " + swing.lean());
            }
            check(helper, farthest[0] > 2.0F && farthest[1] > farthest[0] + 2.0F && farthest[2] > farthest[1] + 2.0F && farthest[2] <= 38.001F,
                    "the harder the farther, and never over: " + farthest[0] + ", " + farthest[1] + ", " + farthest[2] + (hanging ? " on a chain" : " on its stand"));
            BagSwing beaten = new BagSwing();
            for (int t = 0; t < 200; t++) {
                beaten.strike(Mth.HALF_PI, 1000.0F, hanging);
                beaten.tick(hanging);
                check(helper, beaten.lean() <= 38.001F, "nor however often: " + beaten.lean());
            }
            for (int t = 0; t < (hanging ? 6 : 2); t++) {
                beaten.tick(hanging);
            }
            check(helper, beaten.lean() < 25.0F, "and let be, it comes back at once: " + beaten.lean());
            BagSwing walked = new BagSwing();
            for (int t = 0; t < 10; t++) {
                walked.shove(0.0, 0.2, hanging);
                walked.tick(hanging);
            }
            check(helper, walked.z(1.0F) > 0.5F && walked.lean() < 38.0F, "walked into, it gives way: " + walked.z(1.0F));
        }
        helper.succeed();
    }

    /** Add-ons look it up as the game runs, to go on without it beside an older Nookworks: its name and parameter stay (docs/compat.md). */
    private static void addOnsName(GameTestHelper helper) {
        try {
            Method weakPoint = Class.forName("dev.nookworks.punchingbag.PunchingBagEntity").getMethod("weakPoint", Entity.class);
            check(helper, Modifier.isStatic(weakPoint.getModifiers()) && weakPoint.getReturnType() == void.class, "static, saying nothing: " + weakPoint);
        } catch (ReflectiveOperationException e) {
            check(helper, false, "add-ons no longer find it: " + e);
        }
        helper.succeed();
    }

    /** Its item, held by somebody above you, was an open ring: no box of the model had a lower face (the re-reading of 2026-12-26). */
    private static void underside(GameTestHelper helper) {
        try (var in = PunchingBagTests.class.getResourceAsStream("/assets/nookworks/models/item/punching_bag.json")) {
            var boxes = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("elements");
            double foot = 16.0;
            boolean seen = false;
            for (var box : boxes) {
                double from = box.getAsJsonObject().getAsJsonArray("from").get(1).getAsDouble();
                boolean below = box.getAsJsonObject().getAsJsonObject("faces").has("down");
                seen = from < foot ? below : seen || from == foot && below;
                foot = Math.min(foot, from);
            }
            check(helper, seen, "the lowest of its boxes, at " + foot + ", is seen from below");
        } catch (IOException e) {
            check(helper, false, "its model is there: " + e);
        }
        helper.succeed();
    }

    private static void numbers(GameTestHelper helper) {
        record Case(float damage, String text) {}
        for (Case c : List.of(new Case(1.0F, "1"), new Case(7.25F, "7.3"), new Case(0.04F, "0"), new Case(6.96F, "7"), new Case(99.94F, "99.9"), new Case(99.97F, "100"),
                new Case(123.6F, "124"), new Case(9999.4F, "9,999"), new Case(9999.7F, "10k"), new Case(12345.0F, "12.3k"), new Case(999_960.0F, "1M"),
                new Case(1_250_000.0F, "1.3M"), new Case(2.0E9F, "2B"), new Case(Float.MAX_VALUE, "∞"), new Case(Float.POSITIVE_INFINITY, "∞"))) {
            check(helper, BagNumbers.text(c.damage()).equals(c.text()), c.damage() + " is written " + c.text() + ", not " + BagNumbers.text(c.damage()));
        }
        helper.succeed();
    }
}
