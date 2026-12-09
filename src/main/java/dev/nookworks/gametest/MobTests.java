package dev.nookworks.gametest;

import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.InteractionResult;
import net.minecraft.util.RandomSource;
import net.minecraft.core.registries.Registries;
import dev.nookworks.item.WoolShearsItem;
import static dev.nookworks.gametest.MachineTests.placeByHand;
import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import dev.nookworks.mobcapture.MobBottleItem;
import dev.nookworks.mobcapture.SpawnEggBrewerBlockEntity;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.Tags;

/** The Mob Bottle and the Spawn Egg Brewer; the Fine Shears (id wool_shears). */
final class MobTests {
    static void register() {
        test("mob_bottle_captures_weak_mob", MobTests::bottleCapturesWeakMob);
        test("mob_bottle_refuses_healthy_mob", MobTests::bottleRefusesHealthyMob);
        test("mob_bottle_releases_mob", MobTests::bottleReleasesMob);
        test("mob_bottle_leaves_pets_alone", MobTests::bottleLeavesPetsAlone);
        test("mob_bottle_drops_the_lead", MobTests::bottleDropsTheLead);
        test("spawn_egg_brewer_makes_egg", MobTests::brewerMakesSpawnEgg);
        test("spawn_egg_brewer_hopper_sides", MobTests::brewerHopperSides);
        test("spawn_egg_brewer_gives_back_what_the_mob_carried", MobTests::brewerGivesBackCarried);
        test("spawn_egg_brewer_keeps_its_powder_when_moved", MobTests::brewerKeepsPowder);
        test("wool_shears_shear_a_sheep_and_leave_its_lead", MobTests::woolShearsKeepTheLead);
        test("wool_shears_give_a_wool_more_now_and_then", MobTests::woolShearsBonus);
        test("wool_shears_work_in_a_dispenser", 40, MobTests::woolShearsDispensed);
        test("wool_shears_take_fortune", MobTests::woolShearsEnchantments);
        test("fine_shears_mine_carve_and_harvest_as_vanilla_shears", MobTests::fineShearsOnBlocks);
        test("fine_shears_shear_mobs_and_leave_every_lead", MobTests::fineShearsOnMobs);
        test("fine_shears_in_the_other_hand_or_on_a_mob_someone_else_holds", MobTests::fineShearsOtherHand);
        test("fine_shears_in_a_dispenser_harvest_and_leave_leads", 40, MobTests::fineShearsDispensedLikeVanilla);
    }

    // ---- Wool Shears ----

    /** White wool lying in the test's area, counted. */
    private static int woolLying(GameTestHelper helper) {
        return helper.getEntities(EntityTypes.ITEM).stream().filter(item -> item.getItem().is(Items.WOOL.white()))
                .mapToInt(item -> item.getItem().getCount()).sum();
    }

    /**
     * A click with them on a sheep the player leads shears it and leaves the lead on - through the game's own way in, the
     * click on the entity - where vanilla's shears cut the lead and leave the wool (1.21.6 on).
     */
    static void woolShearsKeepTheLead(GameTestHelper helper) {
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Sheep sheep = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new BlockPos(3, 1, 3));
        sheep.setColor(DyeColor.WHITE);
        sheep.setLeashedTo(player, true);
        ItemStack shears = new ItemStack(ModItems.WOOL_SHEARS.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, shears);
        InteractionResult result = player.interactOn(sheep, InteractionHand.MAIN_HAND, sheep.position());
        check(helper, result.consumesAction(), "the click is taken: " + result);
        check(helper, sheep.isSheared(), "the sheep is shorn");
        check(helper, sheep.isLeashed() && sheep.getLeashHolder() == player, "and still on its lead");
        check(helper, shears.getDamageValue() == 1, "the shears wear one: " + shears.getDamageValue());
        int wool = woolLying(helper);
        check(helper, wool >= 1 && wool <= 4, "its wool lies there: " + wool);
        check(helper, helper.getEntities(EntityTypes.ITEM).stream().noneMatch(item -> item.getItem().is(Items.LEAD)), "no lead dropped");
        rightClick(player, sheep);
        check(helper, shears.getDamageValue() == 1, "a shorn sheep is not shorn again");
        // an empty-handed click lets go a mob you lead, and vanilla's let any other item do it too: these never do
        // (the user, 2026-11-30: everything vanilla's shears do but take a lead off)
        check(helper, sheep.isLeashed() && sheep.getLeashHolder() == player, "a second click on the shorn sheep leaves its lead on");
        // vanilla's, for the record: the lead goes, the wool stays
        Sheep other = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new BlockPos(1, 1, 1));
        other.setLeashedTo(player, true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        player.interactOn(other, InteractionHand.MAIN_HAND, other.position());
        check(helper, !other.isLeashed() && !other.isSheared(), "vanilla's shears cut the lead first");
        helper.succeed();
    }

    /** A wool more one time in three, and Fortune a roll more a level: about a third of a wool without, one and a third at III. */
    static void woolShearsBonus(GameTestHelper helper) {
        RandomSource random = RandomSource.create(20261004L);
        int runs = 6000;
        double plain = 0;
        double fortune = 0;
        for (int i = 0; i < runs; i++) {
            plain += WoolShearsItem.bonus(random, 0);
            fortune += WoolShearsItem.bonus(random, 3);
        }
        plain /= runs;
        fortune /= runs;
        check(helper, Math.abs(plain - 1 / 3.0) < 0.03, "a third of a wool more without Fortune: " + plain);
        check(helper, Math.abs(fortune - 4 / 3.0) < 0.06, "about one and a third with Fortune III: " + fortune);
        helper.succeed();
    }

    /** A dispenser holding them, powered, shears the sheep in front of it - tied to a post - and leaves its lead on. */
    static void woolShearsDispensed(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 2);
        helper.setBlock(at.east(2), Blocks.OAK_FENCE);
        LeashFenceKnotEntity post = LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(at.east(2)));
        helper.setBlock(at, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        ((DispenserBlockEntity) helper.getBlockEntity(at, DispenserBlockEntity.class)).setItem(0, new ItemStack(ModItems.WOOL_SHEARS.get()));
        Sheep sheep = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, at.east());
        sheep.setColor(DyeColor.WHITE);
        sheep.setLeashedTo(post, true);
        helper.setBlock(at.west(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(10, () -> {
            check(helper, sheep.isSheared(), "the sheep in front is shorn");
            check(helper, sheep.isLeashed(), "its lead left on");
            ItemStack inside = helper.getBlockEntity(at, DispenserBlockEntity.class).getItem(0);
            check(helper, inside.is(ModItems.WOOL_SHEARS.get()) && inside.getDamageValue() == 1, "the shears stay in it, worn one: " + inside);
            check(helper, woolLying(helper) >= 1, "its wool lies there");
            helper.succeed();
        });
    }

    /** Fortune goes on them (and Unbreaking and Mending, as on any tool that wears); Silk Touch does not, nor Fortune on vanilla's shears. */
    static void woolShearsEnchantments(GameTestHelper helper) {
        var enchantments = helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        ItemStack shears = new ItemStack(ModItems.WOOL_SHEARS.get());
        check(helper, shears.supportsEnchantment(enchantments.getOrThrow(Enchantments.FORTUNE)), "Fortune");
        check(helper, shears.isPrimaryItemFor(enchantments.getOrThrow(Enchantments.FORTUNE)), "Fortune at the enchanting table");
        check(helper, shears.supportsEnchantment(enchantments.getOrThrow(Enchantments.UNBREAKING)), "Unbreaking");
        check(helper, shears.supportsEnchantment(enchantments.getOrThrow(Enchantments.MENDING)), "Mending");
        check(helper, shears.supportsEnchantment(enchantments.getOrThrow(Enchantments.EFFICIENCY)), "Efficiency, as vanilla's shears");
        check(helper, !shears.supportsEnchantment(enchantments.getOrThrow(Enchantments.SILK_TOUCH)), "not Silk Touch");
        check(helper, !new ItemStack(Items.SHEARS).supportsEnchantment(enchantments.getOrThrow(Enchantments.FORTUNE)), "vanilla's shears take no Fortune");
        helper.succeed();
    }

    // ---- Fine Shears: all vanilla's shears do but take a lead off (the user, 2026-11-30) ----

    private static InteractionResult useOn(ServerPlayer player, BlockPos at) {
        return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false));
    }

    /**
     * A right click on {@code entity} as the client makes it (Minecraft.startUseItem): the main hand, and unless that was
     * a success, the off hand too - an empty off hand on a mob you lead lets it go, which a main-hand-only test missed
     * (the agent client, 2026-11-30).
     */
    private static void rightClick(ServerPlayer player, net.minecraft.world.entity.Entity entity) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (player.interactOn(entity, hand, entity.position()) instanceof InteractionResult.Success) {
                return;
            }
        }
    }

    private static int lying(GameTestHelper helper, net.minecraft.world.item.Item item) {
        return helper.getEntities(EntityTypes.ITEM).stream().filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }

    /**
     * Every action of vanilla's shears is theirs; other mods count them as shears (#c:tools/shear); leaves, cobwebs, wool
     * and vines are mined as fast and drop themselves to them; a pumpkin is carved and a full beehive harvested by a
     * click, each a use.
     */
    static void fineShearsOnBlocks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ItemStack fine = new ItemStack(ModItems.WOOL_SHEARS.get());
        ItemStack plain = new ItemStack(Items.SHEARS);
        for (ItemAbility ability : ItemAbilities.DEFAULT_SHEARS_ACTIONS) {
            check(helper, fine.canPerformAction(ability), "they can " + ability.name());
        }
        check(helper, fine.is(Tags.Items.TOOLS_SHEAR), "counted as shears (#c:tools/shear)");
        for (Block block : List.of(Blocks.OAK_LEAVES, Blocks.COBWEB, Blocks.WOOL.white(), Blocks.VINE)) {
            BlockState state = block.defaultBlockState();
            check(helper, fine.getDestroySpeed(state) == plain.getDestroySpeed(state) && plain.getDestroySpeed(state) > 1.0F,
                    block + " mined as fast as with vanilla's shears: " + fine.getDestroySpeed(state));
        }
        BlockPos somewhere = helper.absolutePos(new BlockPos(1, 1, 1));
        for (Block block : List.of(Blocks.OAK_LEAVES, Blocks.COBWEB, Blocks.SHORT_GRASS, Blocks.VINE)) {
            List<ItemStack> drops = Block.getDrops(block.defaultBlockState(), level, somewhere, null, null, fine);
            check(helper, drops.stream().anyMatch(stack -> stack.is(block.asItem())), block + " drops itself to them: " + drops);
        }
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, fine);
        BlockPos pumpkin = new BlockPos(2, 1, 3);
        helper.setBlock(pumpkin, Blocks.PUMPKIN);
        check(helper, useOn(player, helper.absolutePos(pumpkin)).consumesAction()
                && helper.getBlockState(pumpkin).is(Blocks.CARVED_PUMPKIN), "a pumpkin carved");
        check(helper, lying(helper, Items.PUMPKIN_SEEDS) > 0, "its seeds dropped");
        BlockPos hive = new BlockPos(4, 1, 3);
        helper.setBlock(hive, Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL, BeehiveBlock.MAX_HONEY_LEVELS));
        useOn(player, helper.absolutePos(hive));
        check(helper, helper.getBlockState(hive).getValue(BeehiveBlock.HONEY_LEVEL) == 0, "a full beehive harvested");
        check(helper, lying(helper, Items.HONEYCOMB) > 0, "its honeycomb dropped");
        check(helper, fine.getDamageValue() == 2, "a use each: " + fine.getDamageValue());
        helper.succeed();
    }

    /**
     * A mooshroom and a snow golem shorn as vanilla's shears shear them; a saddled pig on a lead has its saddle taken off
     * and keeps the lead; a cow on a lead, or tied to a post, keeps it - where vanilla's shears cut it.
     */
    static void fineShearsOnMobs(GameTestHelper helper) {
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        ItemStack fine = new ItemStack(ModItems.WOOL_SHEARS.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, fine);
        MushroomCow mooshroom = helper.spawnWithNoFreeWill(EntityTypes.MOOSHROOM, new BlockPos(1, 1, 1));
        check(helper, player.interactOn(mooshroom, InteractionHand.MAIN_HAND, mooshroom.position()).consumesAction()
                && mooshroom.isRemoved(), "a mooshroom shorn: it turns into a cow");
        check(helper, lying(helper, Items.RED_MUSHROOM) + lying(helper, Items.BROWN_MUSHROOM) > 0, "its mushrooms dropped");
        SnowGolem golem = helper.spawnWithNoFreeWill(EntityTypes.SNOW_GOLEM, new BlockPos(5, 1, 1));
        golem.setPumpkin(true);
        rightClick(player, golem);
        check(helper, !golem.hasPumpkin(), "a snow golem's pumpkin cut off");
        Pig pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(1, 1, 5));
        pig.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        pig.setLeashedTo(player, true);
        rightClick(player, pig);
        check(helper, pig.getItemBySlot(EquipmentSlot.SADDLE).isEmpty(), "a pig's saddle taken off");
        check(helper, pig.isLeashed() && pig.getLeashHolder() == player, "and its lead left on");
        Cow led = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 1, 5));
        led.setLeashedTo(player, true);
        rightClick(player, led);
        check(helper, led.isLeashed() && led.getLeashHolder() == player, "a cow on a lead, nothing to shear: the lead stays on");
        helper.setBlock(new BlockPos(5, 1, 5), Blocks.OAK_FENCE);
        LeashFenceKnotEntity post = LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(new BlockPos(5, 1, 5)));
        Cow tied = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(5, 1, 4));
        tied.setLeashedTo(post, true);
        rightClick(player, post);
        check(helper, tied.isLeashed() && tied.getLeashHolder() == post, "the post's knot clicked: the cow stays tied");
        check(helper, lying(helper, Items.LEAD) == 0, "no lead dropped");
        check(helper, fine.getDamageValue() == 3, "a use for each shearing, none for the leads: " + fine.getDamageValue());
        // vanilla's, for the record: the same click on the cow cuts its lead
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        rightClick(player, led);
        check(helper, !led.isLeashed(), "vanilla's shears cut the lead");
        helper.succeed();
    }

    /**
     * The r26 review: the Fine Shears in the off hand shear a sheep you lead, the empty main hand not letting it go first;
     * on a wandering trader with his llama on a lead the click passes to the other hand, which trades, and the llama
     * stays on its lead.
     */
    static void fineShearsOtherHand(GameTestHelper helper) {
        @SuppressWarnings("removal")
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.WOOL_SHEARS.get()));
        Sheep sheep = helper.spawnWithNoFreeWill(EntityTypes.SHEEP, new BlockPos(1, 1, 1));
        sheep.setLeashedTo(player, true);
        rightClick(player, sheep);
        check(helper, sheep.isSheared() && sheep.isLeashed() && sheep.getLeashHolder() == player,
                "shears in the other hand shear a sheep you lead, and it stays on its lead");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.WOOL_SHEARS.get()));
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        var trader = helper.spawnWithNoFreeWill(EntityTypes.WANDERING_TRADER, new BlockPos(4, 1, 1));
        var llama = helper.spawnWithNoFreeWill(EntityTypes.TRADER_LLAMA, new BlockPos(4, 1, 4));
        llama.setLeashedTo(trader, true);
        check(helper, !(player.interactOn(trader, InteractionHand.MAIN_HAND, trader.position()) instanceof InteractionResult.Success)
                && llama.isLeashed() && llama.getLeashHolder() == trader,
                "on a trader with his llama the shears pass the click on, the llama still on its lead");
        rightClick(player, trader);
        check(helper, trader.getTradingPlayer() == player && llama.getLeashHolder() == trader, "and the other hand trades");
        trader.setTradingPlayer(null);
        helper.succeed();
    }

    /**
     * Two dispensers holding them, powered: one harvests the full beehive in front of it, as vanilla's shears do there;
     * the other, with a cow tied to a post in front, leaves the lead on and the shears unworn.
     */
    static void fineShearsDispensedLikeVanilla(GameTestHelper helper) {
        BlockPos hiveDispenser = new BlockPos(1, 1, 1);
        BlockPos hive = hiveDispenser.east();
        helper.setBlock(hive, Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL, BeehiveBlock.MAX_HONEY_LEVELS));
        helper.setBlock(hiveDispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        helper.getBlockEntity(hiveDispenser, DispenserBlockEntity.class).setItem(0, new ItemStack(ModItems.WOOL_SHEARS.get()));
        BlockPos cowDispenser = new BlockPos(1, 1, 4);
        helper.setBlock(cowDispenser, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, Direction.EAST));
        helper.getBlockEntity(cowDispenser, DispenserBlockEntity.class).setItem(0, new ItemStack(ModItems.WOOL_SHEARS.get()));
        helper.setBlock(new BlockPos(2, 1, 6), Blocks.OAK_FENCE);
        LeashFenceKnotEntity post = LeashFenceKnotEntity.getOrCreateKnot(helper.getLevel(), helper.absolutePos(new BlockPos(2, 1, 6)));
        Cow cow = helper.spawnWithNoFreeWill(EntityTypes.COW, cowDispenser.east());
        cow.setLeashedTo(post, true);
        helper.setBlock(hiveDispenser.west(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(cowDispenser.west(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(10, () -> {
            check(helper, helper.getBlockState(hive).getValue(BeehiveBlock.HONEY_LEVEL) == 0, "the beehive harvested");
            check(helper, lying(helper, Items.HONEYCOMB) > 0, "its honeycomb dropped");
            check(helper, helper.getBlockEntity(hiveDispenser, DispenserBlockEntity.class).getItem(0).getDamageValue() == 1, "those shears worn one");
            check(helper, cow.isLeashed() && cow.getLeashHolder() == post, "the cow in front still tied");
            check(helper, helper.getBlockEntity(cowDispenser, DispenserBlockEntity.class).getItem(0).getDamageValue() == 0, "those shears unworn");
            helper.succeed();
        });
    }

    // ---- Mob Bottle and Spawn Egg Brewer ----
    static Zombie weakZombie(GameTestHelper helper, float healthFraction) {
        var zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3));
        zombie.setHealth(zombie.getMaxHealth() * healthFraction);
        return zombie;
    }

    static void bottleCapturesWeakMob(GameTestHelper helper) {
        var zombie = weakZombie(helper, 0.5F);
        ServerPlayer player = MockPlayers.inLevel(helper);
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get(), 3));
        check(helper, MobBottleItem.tryCapture(player, InteractionHand.MAIN_HAND, zombie).consumesAction(), "half health: caught");
        check(helper, zombie.isRemoved(), "the zombie is gone");
        check(helper, player.getMainHandItem().getCount() == 2, "one empty bottle used");
        check(helper, player.getInventory().getNonEquipmentItems().stream().anyMatch(s -> MobBottleItem.captured(s) == EntityTypes.ZOMBIE),
                "a zombie bottle is in the inventory");
        helper.succeed();
    }

    static void bottleRefusesHealthyMob(GameTestHelper helper) {
        var zombie = weakZombie(helper, 0.75F);
        ServerPlayer player = MockPlayers.inLevel(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get()));
        MobBottleItem.tryCapture(player, InteractionHand.MAIN_HAND, zombie);
        check(helper, !zombie.isRemoved(), "a healthy zombie stays out");
        check(helper, MobBottleItem.check(player) == MobBottleItem.Refusal.NOT_CAPTURABLE, "players can never be caught");
        check(helper, MobBottleItem.captured(player.getMainHandItem()) == null, "the bottle stays empty");
        helper.succeed();
    }

    static void bottleLeavesPetsAlone(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper);
        Player stranger = helper.makeMockPlayer(GameType.SURVIVAL);
        var wolf = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(3, 1, 3));
        wolf.tame(player);
        wolf.setHealth(1.0F);
        check(helper, MobBottleItem.check(wolf) == MobBottleItem.Refusal.OWNED, "a tamed wolf is refused");
        stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get()));
        MobBottleItem.tryCapture(stranger, InteractionHand.MAIN_HAND, wolf);
        check(helper, !wolf.isRemoved(), "by anyone but its owner, and stays where it is");
        var stray = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(1, 1, 1));
        stray.setHealth(1.0F);
        check(helper, MobBottleItem.check(stray) == MobBottleItem.Refusal.NONE, "a wild wolf can still be caught");
        helper.succeed();
    }

    static void bottleDropsTheLead(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper);
        var pig = helper.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 1, 3));
        pig.setHealth(1.0F);
        pig.setLeashedTo(player, true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.MOB_BOTTLE.get()));
        check(helper, MobBottleItem.tryCapture(player, InteractionHand.MAIN_HAND, pig).consumesAction(), "the pig is caught");
        helper.succeedWhen(() -> helper.assertItemEntityPresent(Items.LEAD, new BlockPos(3, 1, 3), 3.0));
    }

    static void bottleReleasesMob(GameTestHelper helper) {
        ItemStack bottle = MobBottleItem.filled(EntityTypes.PIG);
        check(helper, bottle.getMaxStackSize() == 1, "filled bottles do not stack");
        placeByHand(helper, bottle, new BlockPos(3, 1, 3));
        check(helper, MobBottleItem.captured(bottle) == null, "the bottle is empty after release");
        check(helper, bottle.getMaxStackSize() == 16, "and stacks like an empty bottle again");
        check(helper, pigsNear(helper, new BlockPos(3, 1, 3)) == 1, "one pig was released");
        helper.succeed();
    }

    static int pigsNear(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getEntities(EntityTypes.PIG, new AABB(helper.absolutePos(pos)).inflate(3.0), e -> true).size();
    }

    static void brewerMakesSpawnEgg(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, ModBlocks.SPAWN_EGG_BREWER.get());
        SpawnEggBrewerBlockEntity brewer = helper.getBlockEntity(pos, SpawnEggBrewerBlockEntity.class);
        ItemStack bottle = MobBottleItem.filled(EntityTypes.ZOMBIE);
        bottle.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Strong"));
        brewer.setItem(SpawnEggBrewerBlockEntity.BOTTLE, bottle);
        brewer.setItem(SpawnEggBrewerBlockEntity.EGG, new ItemStack(Items.EGG, 2));
        brewer.setItem(SpawnEggBrewerBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
        for (int i = 0; i < SpawnEggBrewerBlockEntity.BREW_TIME; i++) {
            SpawnEggBrewerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), brewer);
        }
        check(helper, brewer.getItem(SpawnEggBrewerBlockEntity.OUTPUT).is(Items.ZOMBIE_SPAWN_EGG), "a zombie spawn egg is brewed");
        ItemStack left = brewer.getItem(SpawnEggBrewerBlockEntity.BOTTLE);
        check(helper, left.is(ModItems.MOB_BOTTLE.get()) && MobBottleItem.captured(left) == null && left.getCount() == 1,
                "the bottle comes back empty");
        check(helper, "Strong".equals(left.getHoverName().getString()) && left.getMaxStackSize() == 16,
                "keeping its own components (an add-on's stronger bottle stays one), and stacking again");
        check(helper, brewer.getItem(SpawnEggBrewerBlockEntity.EGG).getCount() == 1, "one egg is used");
        check(helper, brewer.getItem(SpawnEggBrewerBlockEntity.FUEL).isEmpty()
                && brewer.fuel() == SpawnEggBrewerBlockEntity.BREWS_PER_FUEL - 1, "one blaze powder gives several brews");
        for (int i = 0; i < 20; i++) {
            SpawnEggBrewerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), brewer);
        }
        check(helper, brewer.progress() == 0, "an empty bottle brews nothing");
        helper.succeed();
    }

    /**
     * A bottled mob's own things fall on the brewer as the egg is made, as they would had it died: a zombie's picked-up
     * helmet, an allay's item. The gear it was born with (a death's small chance) and its loot do not.
     */
    static void brewerGivesBackCarried(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, ModBlocks.SPAWN_EGG_BREWER.get());
        SpawnEggBrewerBlockEntity brewer = helper.getBlockEntity(pos, SpawnEggBrewerBlockEntity.class);
        var zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
        zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        zombie.setGuaranteedDrop(net.minecraft.world.entity.EquipmentSlot.HEAD);
        zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        zombie.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0.0F);
        var allay = helper.spawn(EntityTypes.ALLAY, new BlockPos(5, 2, 1));
        allay.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.EMERALD, 3));
        var piglin = helper.spawn(EntityTypes.PIGLIN, new BlockPos(1, 2, 5));
        piglin.getInventory().addItem(new ItemStack(Items.GOLD_INGOT, 2));
        java.util.List<ItemStack> bottles = java.util.List.of(MobBottleItem.filled(zombie), MobBottleItem.filled(allay),
                MobBottleItem.filled(piglin));
        zombie.discard();
        allay.discard();
        piglin.discard();
        brewer.setItem(SpawnEggBrewerBlockEntity.EGG, new ItemStack(Items.EGG, 3));
        brewer.setItem(SpawnEggBrewerBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
        for (ItemStack bottle : bottles) {
            brewer.setItem(SpawnEggBrewerBlockEntity.BOTTLE, bottle);
            brewer.setItem(SpawnEggBrewerBlockEntity.OUTPUT, ItemStack.EMPTY);
            for (int i = 0; i < SpawnEggBrewerBlockEntity.BREW_TIME; i++) {
                SpawnEggBrewerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), brewer);
            }
        }
        var dropped = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new AABB(helper.absolutePos(pos)).inflate(2.0), e -> true).stream().map(e -> e.getItem()).toList();
        check(helper, dropped.stream().anyMatch(s -> s.is(Items.DIAMOND_HELMET)), "the zombie's picked-up helmet falls: " + dropped);
        check(helper, dropped.stream().anyMatch(s -> s.is(Items.EMERALD) && s.getCount() == 3), "the allay's emeralds fall: " + dropped);
        check(helper, dropped.stream().anyMatch(s -> s.is(Items.GOLD_INGOT) && s.getCount() == 2), "the piglin's pocketed gold falls: " + dropped);
        check(helper, dropped.stream().noneMatch(s -> s.is(Items.IRON_SWORD) || s.is(Items.ROTTEN_FLESH)),
                "not the gear it was born with, nor its loot: " + dropped);
        helper.succeed();
    }

    /** Broken after a brew, a brewer keeps the blaze powder it took in, in its item, and has it again when set down. */
    static void brewerKeepsPowder(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, ModBlocks.SPAWN_EGG_BREWER.get());
        SpawnEggBrewerBlockEntity brewer = helper.getBlockEntity(pos, SpawnEggBrewerBlockEntity.class);
        brewer.setItem(SpawnEggBrewerBlockEntity.BOTTLE, MobBottleItem.filled(EntityTypes.PIG));
        brewer.setItem(SpawnEggBrewerBlockEntity.EGG, new ItemStack(Items.EGG));
        brewer.setItem(SpawnEggBrewerBlockEntity.FUEL, new ItemStack(Items.BLAZE_POWDER));
        for (int i = 0; i < SpawnEggBrewerBlockEntity.BREW_TIME; i++) {
            SpawnEggBrewerBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(pos), helper.getBlockState(pos), brewer);
        }
        int left = SpawnEggBrewerBlockEntity.BREWS_PER_FUEL - 1;
        check(helper, brewer.fuel() == left, "one brew used of the powder's " + SpawnEggBrewerBlockEntity.BREWS_PER_FUEL);
        var drops = net.minecraft.world.level.block.Block.getDrops(helper.getBlockState(pos), helper.getLevel(),
                helper.absolutePos(pos), brewer, null, ItemStack.EMPTY);
        check(helper, drops.size() == 1 && Integer.valueOf(left).equals(drops.get(0).get(dev.nookworks.registry.ModDataComponents.BREWS_LEFT.get())),
                "its item keeps the brews left: " + drops);
        BlockPos other = new BlockPos(5, 1, 3);
        helper.setBlock(other, ModBlocks.SPAWN_EGG_BREWER.get());
        SpawnEggBrewerBlockEntity again = helper.getBlockEntity(other, SpawnEggBrewerBlockEntity.class);
        again.applyComponentsFromItemStack(drops.get(0));
        check(helper, again.fuel() == left, "set down again, it has them: " + again.fuel());
        helper.succeed();
    }

    static void brewerHopperSides(GameTestHelper helper) {
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, ModBlocks.SPAWN_EGG_BREWER.get());
        SpawnEggBrewerBlockEntity brewer = helper.getBlockEntity(pos, SpawnEggBrewerBlockEntity.class);
        check(helper, brewer.canPlaceItemThroughFace(SpawnEggBrewerBlockEntity.BOTTLE, MobBottleItem.filled(EntityTypes.PIG), Direction.UP), "filled bottles in");
        check(helper, !brewer.canPlaceItem(SpawnEggBrewerBlockEntity.BOTTLE, new ItemStack(ModItems.MOB_BOTTLE.get())), "empty bottles are refused");
        check(helper, !brewer.canPlaceItem(SpawnEggBrewerBlockEntity.EGG, new ItemStack(Items.WHEAT_SEEDS)), "only eggs in the egg slot");
        check(helper, brewer.canTakeItemThroughFace(SpawnEggBrewerBlockEntity.OUTPUT, new ItemStack(Items.PIG_SPAWN_EGG), Direction.DOWN)
                && !brewer.canTakeItemThroughFace(SpawnEggBrewerBlockEntity.EGG, new ItemStack(Items.EGG), Direction.DOWN), "eggs stay in");
        check(helper, brewer.canTakeItemThroughFace(SpawnEggBrewerBlockEntity.BOTTLE, new ItemStack(ModItems.MOB_BOTTLE.get()), Direction.DOWN)
                && !brewer.canTakeItemThroughFace(SpawnEggBrewerBlockEntity.BOTTLE, MobBottleItem.filled(EntityTypes.PIG), Direction.DOWN),
                "an emptied bottle comes out below, a full one does not");
        helper.succeed();
    }

    private MobTests() {}
}
