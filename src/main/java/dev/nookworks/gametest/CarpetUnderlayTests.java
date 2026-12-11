package dev.nookworks.gametest;

import java.util.List;

import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import org.jspecify.annotations.Nullable;

import dev.nookworks.feature.CarpetUnderlay;
import dev.nookworks.registry.ModKitchen;
import dev.nookworks.registry.ModWoods;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.MossyCarpetBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A carpet under the bed and the seats on it (the author, 2026-12-10/11, {@link CarpetUnderlay}): a bed, chair, stool,
 * bench or desk placed onto a laid carpet goes into the carpet's square and the carpet stays under it; everything else
 * keeps vanilla's placing; the carpet follows the square when the thing is broken, blown up or moved by a piston - nothing
 * lost, nothing doubled.
 */
final class CarpetUnderlayTests {
    private CarpetUnderlayTests() {}

    /** Passed over when a pack or a world switches the part off. */
    static final String[] NEED_PART = {"carpet_underlay_rug_joins_round_a_chair", "carpet_underlay_takes_beds_and_seats", "carpet_underlay_under_a_bed_square_by_square",
        "carpet_underlay_stays_when_its_thing_is_broken", "carpet_underlay_drops_when_blown_up",
        "carpet_underlay_stays_when_a_piston_pulls_its_thing_away", "carpet_underlay_drops_when_a_piston_pushes_into_it",
        "carpet_underlay_takes_pale_moss_by_a_wall", "carpet_underlay_another_mods_asking_drops_nothing",
        "carpet_underlay_settles_a_thing_gone_without_a_word"};

    static void register() {
        test("carpet_underlay_takes_beds_and_seats", CarpetUnderlayTests::takes);
        test("carpet_underlay_under_a_bed_square_by_square", CarpetUnderlayTests::bed);
        test("carpet_underlay_keeps_vanilla_for_everything_else", CarpetUnderlayTests::vanilla);
        test("carpet_underlay_stays_when_its_thing_is_broken", CarpetUnderlayTests::broken);
        test("carpet_underlay_drops_when_blown_up", CarpetUnderlayTests::blownUp);
        test("carpet_underlay_stays_when_a_piston_pulls_its_thing_away", CarpetUnderlayTests::pulled);
        test("carpet_underlay_drops_when_a_piston_pushes_into_it", CarpetUnderlayTests::pushed);
        test("carpet_underlay_takes_pale_moss_by_a_wall", CarpetUnderlayTests::paleMoss);
        test("carpet_underlay_rug_joins_round_a_chair", CarpetUnderlayTests::rug);
        test("new_colour_bed_places_and_drops_once", CarpetUnderlayTests::newBed);
        test("new_colour_cushion_placed_sat_on_and_dropped", CarpetUnderlayTests::newCushion);
        test("new_colours_wash_white_and_burn", CarpetUnderlayTests::washAndBurn);
        test("carpet_underlay_another_mods_asking_drops_nothing", CarpetUnderlayTests::asking);
        test("carpet_underlay_settles_a_thing_gone_without_a_word", 120, CarpetUnderlayTests::quietlyGone);
    }

    private static @Nullable BlockState laid(GameTestHelper helper, BlockPos pos) {
        return CarpetUnderlay.under(helper.getLevel(), helper.absolutePos(pos));
    }

    /** Right-clicks the top of {@code pos} holding {@code stack}, as the game makes a click (the item, then the block). */
    private static void clickTop(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos) {
        click(helper, player, stack, pos, Direction.UP);
    }

    /** Right-clicks {@code face} of {@code pos} holding {@code stack}. */
    private static void click(GameTestHelper helper, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(pos);
        Vec3 point = Vec3.atCenterOf(at).relative(face, face == Direction.UP ? -0.5 + 1.0 / 16.0 : 0.5);
        player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND, new BlockHitResult(point, face, at, false));
    }

    private static int lying(GameTestHelper helper, Item item) {
        int n = 0;
        for (ItemEntity entity : helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(3))) {
            if (entity.getItem().is(item)) {
                n += entity.getItem().getCount();
            }
        }
        return n;
    }

    /** A chair, a stool, a bench and a desk each set onto a carpet: in its square, the carpet kept under it. */
    private static void takes(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        record Case(Item item, Block block, BlockPos pos) {}
        Case[] cases = {
            new Case(ModWoods.CHAIR_ITEMS.get("oak").get(), ModWoods.CHAIRS.get("oak").get(), new BlockPos(1, 1, 1)),
            new Case(ModWoods.STOOL_ITEMS.get("spruce").get(), ModWoods.STOOLS.get("spruce").get(), new BlockPos(3, 1, 1)),
            new Case(ModWoods.BENCH_ITEMS.get("birch").get(), ModWoods.BENCHES.get("birch").get(), new BlockPos(5, 1, 1)),
            new Case(ModWoods.DESK_ITEMS.get("dawnwood").get(), ModWoods.DESKS.get("dawnwood").get(), new BlockPos(1, 1, 3)),
        };
        for (Case c : cases) {
            helper.setBlock(c.pos(), Blocks.CARPET.pick(DyeColor.RED));
            ItemStack stack = new ItemStack(c.item(), 2);
            clickTop(helper, player, stack, c.pos());
            BlockState there = helper.getBlockState(c.pos());
            check(helper, there.is(c.block()), c.item() + " goes into the carpet's square: " + there);
            check(helper, helper.getBlockState(c.pos().above()).isAir(), c.item() + " not one square up");
            BlockState carpet = laid(helper, c.pos());
            check(helper, carpet != null && carpet.is(Blocks.CARPET.pick(DyeColor.RED)), c.item() + " has the carpet under it: " + carpet);
            check(helper, stack.getCount() == 1, c.item() + " used once: " + stack.getCount());
        }
        // aimed into the carpet's square from a side: a stool clicked onto a stone's side, the carpet beside it
        BlockPos stone = new BlockPos(5, 1, 3);
        helper.setBlock(stone, Blocks.STONE);
        BlockPos sideCarpet = stone.west();
        helper.setBlock(sideCarpet, Blocks.MOSS_CARPET);
        click(helper, player, new ItemStack(ModWoods.STOOL_ITEMS.get("oak").get()), stone, Direction.WEST);
        check(helper, helper.getBlockState(sideCarpet).is(ModWoods.STOOLS.get("oak").get()),
                "a stool aimed into the carpet's square from a side goes in: " + helper.getBlockState(sideCarpet));
        BlockState moss = laid(helper, sideCarpet);
        check(helper, moss != null && moss.is(Blocks.MOSS_CARPET), "the moss carpet kept under it: " + moss);
        check(helper, lying(helper, Items.CARPET.pick(DyeColor.RED)) == 0 && lying(helper, Items.MOSS_CARPET) == 0, "no carpet dropped");
        helper.succeed();
    }

    /**
     * Another mod's placing event on a laid carpet's square - asking whether it may place there, the carpet still in it -
     * gives no carpet (r113: one dropped, the carpet staying, two from one). Nor does one naming a carpet another mod
     * has put something else over: that carpet is the other mod's to give back, as with any block it overwrites.
     */
    private static void asking(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, Blocks.CARPET.pick(DyeColor.RED));
        BlockPos at = helper.absolutePos(pos);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, at), level.getBlockState(at.below()), player));
        check(helper, helper.getBlockState(pos).is(Blocks.CARPET.pick(DyeColor.RED)), "the carpet is still there: " + helper.getBlockState(pos));
        check(helper, lying(helper, Items.CARPET.pick(DyeColor.RED)) == 0, "and none dropped beside it: " + lying(helper, Items.CARPET.pick(DyeColor.RED)));

        BlockPos over = new BlockPos(3, 1, 1);
        helper.setBlock(over, Blocks.CARPET.pick(DyeColor.BLUE));
        BlockPos overAt = helper.absolutePos(over);
        var snapshot = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, overAt);
        helper.setBlock(over, Blocks.STONE);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                snapshot, level.getBlockState(overAt.below()), player));
        check(helper, lying(helper, Items.CARPET.pick(DyeColor.BLUE)) == 0, "a carpet another mod overwrote is its to give back: " + lying(helper, Items.CARPET.pick(DyeColor.BLUE)));

        // the control: a chair a player sets on a carpet still keeps it under it
        BlockPos chair = new BlockPos(5, 1, 1);
        helper.setBlock(chair, Blocks.CARPET.pick(DyeColor.GREEN));
        clickTop(helper, player, new ItemStack(ModWoods.CHAIR_ITEMS.get("oak").get()), chair);
        BlockState under = laid(helper, chair);
        check(helper, under != null && under.is(Blocks.CARPET.pick(DyeColor.GREEN)), "the control: a chair keeps its carpet under it: " + under);
        helper.succeed();
    }

    /**
     * A chair taken off its carpet without a word to the blocks round it (a strict /setblock, another mod moving it
     * quietly) left the carpet listed under the empty square, drawn but not there (r113). Within a second or so the
     * carpet is back as a block (the control: right after, nothing has heard it go).
     */
    private static void quietlyGone(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, Blocks.CARPET.pick(DyeColor.RED));
        clickTop(helper, player, new ItemStack(ModWoods.CHAIR_ITEMS.get("oak").get()), pos);
        check(helper, laid(helper, pos) != null, "the chair is on the carpet");
        helper.getLevel().setBlock(helper.absolutePos(pos), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS); // no neighbour told
        check(helper, laid(helper, pos) != null, "nothing heard it go: the carpet still listed under the empty square");
        helper.runAfterDelay(CarpetUnderlay.CHECK_TICKS + 5, () -> {
            check(helper, helper.getBlockState(pos).is(Blocks.CARPET.pick(DyeColor.RED)), "the carpet is back as a block: " + helper.getBlockState(pos));
            check(helper, laid(helper, pos) == null, "and no longer listed");
            check(helper, lying(helper, Items.CARPET.pick(DyeColor.RED)) == 0, "nothing dropped");
            helper.succeed();
        });
    }

    /** A bed on two carpets keeps both; one half on a carpet keeps that one; the half on the bare floor has none. */
    private static void bed(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setYRot(0.0F); // facing south: the head goes one square south of the foot
        BlockPos both = new BlockPos(1, 1, 1);
        BlockPos footOnly = new BlockPos(3, 1, 1);
        BlockPos headOnly = new BlockPos(5, 1, 1);
        helper.setBlock(both, Blocks.CARPET.pick(DyeColor.BLUE));
        helper.setBlock(both.south(), Blocks.CARPET.pick(DyeColor.WHITE));
        helper.setBlock(footOnly, Blocks.CARPET.pick(DyeColor.BLUE));
        helper.setBlock(headOnly.south(), Blocks.CARPET.pick(DyeColor.WHITE));
        clickTop(helper, player, new ItemStack(Items.BED.pick(DyeColor.RED)), both);
        clickTop(helper, player, new ItemStack(Items.BED.pick(DyeColor.RED)), footOnly);
        clickTop(helper, player, new ItemStack(Items.BED.pick(DyeColor.RED)), headOnly.below()); // the foot on the bare floor
        for (BlockPos foot : new BlockPos[] {both, footOnly, headOnly}) {
            BlockState f = helper.getBlockState(foot);
            BlockState h = helper.getBlockState(foot.south());
            check(helper, f.is(Blocks.BED.pick(DyeColor.RED)) && f.getValue(BedBlock.PART) == BedPart.FOOT && h.is(Blocks.BED.pick(DyeColor.RED))
                    && h.getValue(BedBlock.PART) == BedPart.HEAD, "a whole bed at floor level from " + foot + ": " + f + ", " + h);
        }
        check(helper, laid(helper, both) != null && laid(helper, both).is(Blocks.CARPET.pick(DyeColor.BLUE)), "both: blue under the foot");
        check(helper, laid(helper, both.south()) != null && laid(helper, both.south()).is(Blocks.CARPET.pick(DyeColor.WHITE)), "both: white under the head");
        check(helper, laid(helper, footOnly) != null && laid(helper, footOnly.south()) == null, "foot only: the foot's carpet, none under the head");
        check(helper, laid(helper, headOnly) == null && laid(helper, headOnly.south()) != null, "head only: the head's carpet, none under the foot");
        // broken, each square has its carpet back as a block, and the bare one none
        ServerPlayer breaker = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        breaker.gameMode.destroyBlock(helper.absolutePos(both));
        breaker.gameMode.destroyBlock(helper.absolutePos(headOnly));
        check(helper, helper.getBlockState(both).is(Blocks.CARPET.pick(DyeColor.BLUE)) && helper.getBlockState(both.south()).is(Blocks.CARPET.pick(DyeColor.WHITE)),
                "a bed broken leaves both carpets: " + helper.getBlockState(both) + ", " + helper.getBlockState(both.south()));
        check(helper, helper.getBlockState(headOnly).isAir() && helper.getBlockState(headOnly.south()).is(Blocks.CARPET.pick(DyeColor.WHITE)),
                "the half bed: its carpet back, the bare square empty");
        check(helper, laid(helper, both) == null && laid(helper, both.south()) == null && laid(helper, headOnly.south()) == null,
                "nothing left listed");
        check(helper, lying(helper, Items.CARPET.pick(DyeColor.BLUE)) == 0 && lying(helper, Items.CARPET.pick(DyeColor.WHITE)) == 0, "no carpet dropped as well");
        helper.succeed();
    }

    /**
     * Everything but a bed or a seat clicked onto a carpet keeps vanilla's placing: a candle, a chest, a plate, a door, a
     * flower and another carpet. The carpet stays a carpet block and nothing is listed; the chest goes one square up, onto
     * the carpet; the others find no footing on a carpet and are not placed (the flower no soil).
     */
    private static void vanilla(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        record Case(Item item, Block block, BlockPos pos) {}
        Case[] cases = {
            new Case(Items.CANDLE, Blocks.CANDLE, new BlockPos(1, 1, 1)),
            new Case(Items.CHEST, Blocks.CHEST, new BlockPos(3, 1, 1)),
            new Case(ModKitchen.PLATE_ITEM.get(), ModKitchen.PLATE.get(), new BlockPos(5, 1, 1)),
            new Case(Items.OAK_DOOR, Blocks.OAK_DOOR, new BlockPos(1, 1, 4)),
            new Case(Items.POPPY, Blocks.POPPY, new BlockPos(3, 1, 4)),
        };
        for (Case c : cases) {
            helper.setBlock(c.pos(), Blocks.CARPET.pick(DyeColor.GREEN));
            clickTop(helper, player, new ItemStack(c.item(), 2), c.pos());
            check(helper, helper.getBlockState(c.pos()).is(Blocks.CARPET.pick(DyeColor.GREEN)),
                    c.item() + ": the carpet stays a carpet block: " + helper.getBlockState(c.pos()));
            check(helper, laid(helper, c.pos()) == null && laid(helper, c.pos().above()) == null, c.item() + ": nothing listed");
        }
        check(helper, helper.getBlockState(new BlockPos(3, 2, 1)).is(Blocks.CHEST), "the chest one square up, on the carpet, as in vanilla");

        BlockPos carpet = new BlockPos(5, 1, 4);
        helper.setBlock(carpet, Blocks.CARPET.pick(DyeColor.GREEN));
        clickTop(helper, player, new ItemStack(Items.CARPET.pick(DyeColor.RED)), carpet);
        check(helper, helper.getBlockState(carpet).is(Blocks.CARPET.pick(DyeColor.GREEN)), "the carpet clicked stays a carpet");
        check(helper, helper.getBlockState(carpet.above()).is(Blocks.CARPET.pick(DyeColor.RED)), "the other carpet goes one square up, as in vanilla");
        check(helper, laid(helper, carpet) == null && laid(helper, carpet.above()) == null, "no carpet under a carpet");
        check(helper, lying(helper, Items.CARPET.pick(DyeColor.GREEN)) == 0, "no carpet dropped");
        helper.succeed();
    }

    /**
     * A pale moss carpet by a wall, its moss up the wall and one square higher (as vanilla grows it there), takes a chair:
     * the carpet is kept lying flat and drawn with its moss up the wall; the moss above, which needs its carpet below, goes
     * as vanilla's does, dropping nothing. The chair broken, the carpet is back with its moss up the wall again. The moss
     * above a carpet alone is no carpet to set things on.
     */
    private static void paleMoss(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos.north(), Blocks.STONE);
        helper.setBlock(pos.north().above(), Blocks.STONE);
        EnumProperty<WallSide> north = MossyCarpetBlock.getPropertyForFace(Direction.NORTH);
        helper.setBlock(pos, Blocks.PALE_MOSS_CARPET.defaultBlockState().setValue(north, WallSide.TALL));
        BlockState topper = Blocks.PALE_MOSS_CARPET.defaultBlockState().setValue(BlockStateProperties.BOTTOM, false).setValue(north, WallSide.LOW);
        helper.setBlock(pos.above(), topper);
        check(helper, !CarpetUnderlay.laysUnder(topper), "the moss up a wall above its carpet is not a carpet to set things on");

        clickTop(helper, player, new ItemStack(ModWoods.CHAIR_ITEMS.get("oak").get()), pos);
        check(helper, helper.getBlockState(pos).is(ModWoods.CHAIRS.get("oak").get()), "the chair goes into the pale moss's square: " + helper.getBlockState(pos));
        BlockState kept = laid(helper, pos);
        check(helper, kept != null && kept.is(Blocks.PALE_MOSS_CARPET) && kept.getValue(BlockStateProperties.BOTTOM)
                && kept.getValue(north) == WallSide.NONE, "kept under it lying flat: " + kept);
        BlockState drawn = CarpetUnderlay.drawn(helper.getLevel(), helper.absolutePos(pos), kept);
        check(helper, drawn.getValue(north) == WallSide.LOW && drawn.getValue(MossyCarpetBlock.getPropertyForFace(Direction.SOUTH)) == WallSide.NONE,
                "drawn with its moss up the wall, none where no wall is: " + drawn);
        check(helper, helper.getBlockState(pos.above()).isAir(), "the moss above, with no carpet below it now, gone as vanilla's: " + helper.getBlockState(pos.above()));

        player.gameMode.destroyBlock(helper.absolutePos(pos));
        BlockState back = helper.getBlockState(pos);
        check(helper, back.is(Blocks.PALE_MOSS_CARPET) && back.getValue(BlockStateProperties.BOTTOM) && back.getValue(north) == WallSide.LOW,
                "the chair broken, the pale moss carpet is back with its moss up the wall: " + back);
        check(helper, laid(helper, pos) == null, "and no longer listed");
        helper.runAfterDelay(1, () -> {
            check(helper, lying(helper, Items.PALE_MOSS_CARPET) == 0, "no pale moss dropped (the moss above drops nothing, the carpet came back)");
            helper.succeed();
        });
    }

    /**
     * Rugs laid in a row join into one rug; a chair set on the middle one keeps it under it, made a carpet as another mod's
     * are (not in the tag: taken as a carpet block of its own), and the rugs beside go on joining it. A plain carpet in a
     * new colour takes a stool the same way.
     */
    private static void rug(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Block rug = dev.nookworks.registry.ModRugs.RUGS.get(0).get(); // the medallion rug
        BlockPos a = new BlockPos(1, 1, 2), b = a.east(), c = b.east();
        check(helper, !rug.defaultBlockState().is(CarpetUnderlay.CARPETS) && CarpetUnderlay.laysUnder(rug.defaultBlockState()),
                "a rug is no carpet of the tag, yet laid under things as a carpet block is");
        for (BlockPos pos : List.of(a, b, c)) {
            clickTop(helper, player, new ItemStack(rug), pos.below());
        }
        BlockState middle = helper.getBlockState(b);
        check(helper, middle.is(rug) && middle.getValue(dev.nookworks.block.RugBlock.WEST) && middle.getValue(dev.nookworks.block.RugBlock.EAST)
                && !middle.getValue(dev.nookworks.block.RugBlock.NORTH), "the middle rug joins both sides: " + middle);
        clickTop(helper, player, new ItemStack(ModWoods.CHAIR_ITEMS.get("oak").get()), b);
        check(helper, helper.getBlockState(b).is(ModWoods.CHAIRS.get("oak").get()), "the chair goes into the rug's square: " + helper.getBlockState(b));
        BlockState kept = laid(helper, b);
        check(helper, kept != null && kept.is(rug), "the rug kept under it: " + kept);
        check(helper, helper.getBlockState(a).getValue(dev.nookworks.block.RugBlock.EAST) && helper.getBlockState(c).getValue(dev.nookworks.block.RugBlock.WEST),
                "the rugs beside still join it, no border round the chair: " + helper.getBlockState(a) + " " + helper.getBlockState(c));
        BlockState drawn = CarpetUnderlay.drawn(helper.getLevel(), helper.absolutePos(b), kept);
        check(helper, drawn.getValue(dev.nookworks.block.RugBlock.WEST) && drawn.getValue(dev.nookworks.block.RugBlock.EAST), "drawn joined: " + drawn);
        // The client's lookup (with the carpets it keeps while its own placing waits for the server) answers the client's
        // world and its section meshes; in a single-player game it lives beside the server, which must never ask it.
        var clientUnder = CarpetUnderlay.clientUnder;
        BlockState told = rug.defaultBlockState();
        try {
            CarpetUnderlay.clientUnder = pos -> told;
            BlockPos bare = helper.absolutePos(new BlockPos(1, 1, 0));
            check(helper, CarpetUnderlay.underAnywhere(helper.getLevel(), bare) == null, "the server reads its own list, not the client's");
            check(helper, CarpetUnderlay.underAnywhere(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, bare) == told,
                    "a section being drawn asks the client's");
        } finally {
            CarpetUnderlay.clientUnder = clientUnder;
        }

        player.gameMode.destroyBlock(helper.absolutePos(b));
        BlockState back = helper.getBlockState(b);
        check(helper, back.is(rug) && back.getValue(dev.nookworks.block.RugBlock.WEST) && back.getValue(dev.nookworks.block.RugBlock.EAST),
                "the chair broken, the rug is back, joined: " + back);

        Block beige = dev.nookworks.registry.ModRugs.PLAIN.keySet().iterator().next().get();
        BlockPos plain = new BlockPos(1, 1, 4);
        clickTop(helper, player, new ItemStack(beige), plain.below());
        clickTop(helper, player, new ItemStack(ModWoods.STOOL_ITEMS.get("oak").get()), plain);
        BlockState under = laid(helper, plain);
        check(helper, helper.getBlockState(plain).is(ModWoods.STOOLS.get("oak").get()) && under != null && under.is(beige),
                "a beige carpet under a stool: " + helper.getBlockState(plain) + " over " + under);
        helper.runAfterDelay(1, () -> {
            check(helper, lying(helper, rug.asItem()) == 0 && lying(helper, beige.asItem()) == 0, "nothing dropped");
            helper.succeed();
        });
    }

    /**
     * The new colours behave as vanilla's dyed beds and carpets: Soap washes a Navy Bed (both halves) and a Navy Carpet
     * white, and the rugs and the plain carpets catch fire as wool carpets do (r113: Soap passed them by, and fire never
     * took them). Controls: a red bed washes as ever, a white carpet burns, stone does not.
     */
    private static void washAndBurn(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        Block navyBed = dev.nookworks.registry.ModRugs.BEDS.keySet().stream().filter(b -> b.getId().getPath().equals("navy_bed"))
                .findFirst().orElseThrow().get();
        Block navyCarpet = dev.nookworks.registry.ModRugs.PLAIN.keySet().stream().filter(c -> c.getId().getPath().equals("navy_carpet"))
                .findFirst().orElseThrow().get();
        Block whiteBed = Blocks.BED.pick(DyeColor.WHITE);
        for (Block bed : List.of(navyBed, Blocks.BED.pick(DyeColor.RED))) {
            BlockPos foot = bed == navyBed ? new BlockPos(1, 1, 1) : new BlockPos(3, 1, 1);
            helper.setBlock(foot, bed.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.FOOT));
            helper.setBlock(foot.south(), bed.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH).setValue(BedBlock.PART, BedPart.HEAD));
            clickTop(helper, player, new ItemStack(dev.nookworks.registry.ModOil.SOAP.get()), foot);
            check(helper, helper.getBlockState(foot).is(whiteBed) && helper.getBlockState(foot.south()).is(whiteBed),
                    "soap washed the " + bed.getName().getString() + " white, both halves: " + helper.getBlockState(foot) + ", " + helper.getBlockState(foot.south()));
            check(helper, !player.isSleeping(), "rather than going to bed");
        }
        BlockPos carpet = new BlockPos(5, 1, 1);
        helper.setBlock(carpet, navyCarpet);
        clickTop(helper, player, new ItemStack(dev.nookworks.registry.ModOil.SOAP.get()), carpet);
        check(helper, helper.getBlockState(carpet).is(Blocks.CARPET.pick(DyeColor.WHITE)), "soap washed the Navy Carpet white: " + helper.getBlockState(carpet));

        BlockPos at = new BlockPos(1, 1, 4);
        List<Block> burn = new java.util.ArrayList<>(dev.nookworks.registry.ModRugs.RUGS.stream().map(r -> (Block) r.get()).toList());
        dev.nookworks.registry.ModRugs.PLAIN.keySet().forEach(c -> burn.add(c.get()));
        burn.add(Blocks.CARPET.pick(DyeColor.WHITE)); // the control that burns
        for (Block block : burn) {
            helper.setBlock(at, block);
            check(helper, helper.getBlockState(at).isFlammable(helper.getLevel(), helper.absolutePos(at), Direction.UP),
                    block.getName().getString() + " catches fire as a carpet does");
        }
        helper.setBlock(at, Blocks.STONE);
        check(helper, !helper.getBlockState(at).isFlammable(helper.getLevel(), helper.absolutePos(at), Direction.UP), "the control: stone does not burn");
        helper.succeed();
    }

    /** A bed in a new colour is placed as vanilla's, both halves, is one of the beds, and breaking it gives it back once. */
    private static void newBed(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        player.setYRot(0.0F); // facing south: the head one square south of the foot
        Block bed = dev.nookworks.registry.ModRugs.BEDS.keySet().iterator().next().get();
        BlockPos foot = new BlockPos(2, 1, 1);
        clickTop(helper, player, new ItemStack(bed), foot.below());
        BlockState footState = helper.getBlockState(foot), headState = helper.getBlockState(foot.south());
        check(helper, footState.is(bed) && footState.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.FOOT
                && headState.is(bed) && headState.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD,
                "both halves placed: " + footState + " / " + headState);
        check(helper, footState.is(net.minecraft.tags.BlockTags.BEDS) && bed instanceof net.minecraft.world.level.block.BedBlock, "one of the beds");
        player.gameMode.destroyBlock(helper.absolutePos(foot));
        check(helper, helper.getBlockState(foot).isAir() && helper.getBlockState(foot.south()).isAir(), "both halves gone");
        helper.runAfterDelay(1, () -> {
            check(helper, lying(helper, bed.asItem()) == 1, "the bed dropped once: " + lying(helper, bed.asItem()));
            helper.succeed();
        });
    }

    /** A cushion in a new colour is placed on a block's top in its colour, is sat on, and broken gives its own item back. */
    private static void newCushion(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        var item = dev.nookworks.registry.ModRugs.CUSHION_ITEMS.get(2).get(); // navy
        BlockPos stone = new BlockPos(2, 1, 2);
        helper.setBlock(stone, Blocks.STONE);
        ItemStack stack = new ItemStack(item, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(stone);
        player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at).add(0.0, 0.5, 0.0), Direction.UP, at, false)); // the stone's top
        List<dev.nookworks.furniture.NewCushion> cushions = helper.getLevel().getEntitiesOfClass(dev.nookworks.furniture.NewCushion.class,
                new net.minecraft.world.phys.AABB(helper.absolutePos(stone.above())).inflate(0.5));
        check(helper, cushions.size() == 1, "one cushion placed on the stone: " + cushions.size());
        dev.nookworks.furniture.NewCushion cushion = cushions.get(0);
        check(helper, cushion.shade() == 2 && cushion.getColor() == DyeColor.BLUE, "navy, its crumbs blue: " + cushion.shade() + " " + cushion.getColor());
        check(helper, stack.getCount() == 1, "one used: " + stack.getCount());
        cushion.interact(player, InteractionHand.MAIN_HAND, cushion.position());
        check(helper, player.getVehicle() == cushion, "sat on: " + player.getVehicle());
        player.stopRiding();
        cushion.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1.0F);
        helper.runAfterDelay(1, () -> {
            check(helper, cushion.isRemoved(), "broken");
            check(helper, lying(helper, item) == 1, "its own item dropped once: " + lying(helper, item));
            helper.succeed();
        });
    }

    /** A chair broken by a player leaves its carpet as a carpet block; the chair drops once, the carpet not at all. */
    private static void broken(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, Blocks.CARPET.pick(DyeColor.ORANGE));
        clickTop(helper, player, new ItemStack(ModWoods.CHAIR_ITEMS.get("oak").get()), pos);
        check(helper, laid(helper, pos) != null, "the chair stands on the carpet");
        player.gameMode.destroyBlock(helper.absolutePos(pos));
        check(helper, helper.getBlockState(pos).is(Blocks.CARPET.pick(DyeColor.ORANGE)), "the carpet is back as a block: " + helper.getBlockState(pos));
        check(helper, laid(helper, pos) == null, "and no longer listed");
        helper.runAfterDelay(1, () -> {
            check(helper, lying(helper, ModWoods.CHAIR_ITEMS.get("oak").get()) == 1, "the chair dropped once: " + lying(helper, ModWoods.CHAIR_ITEMS.get("oak").get()));
            check(helper, lying(helper, Items.CARPET.pick(DyeColor.ORANGE)) == 0, "the carpet not dropped as well");
            helper.succeed();
        });
    }

    /** Blown up, the chair goes and its carpet drops as an item: one carpet, none left as a block or listed. */
    private static void blownUp(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos pos = new BlockPos(3, 1, 3);
        helper.setBlock(pos, Blocks.CARPET.pick(DyeColor.YELLOW));
        clickTop(helper, player, new ItemStack(ModWoods.CHAIR_ITEMS.get("oak").get()), pos);
        check(helper, laid(helper, pos) != null, "the chair stands on the carpet");
        Vec3 at = helper.absoluteVec(new Vec3(3.5, 1.5, 3.5));
        helper.getLevel().explode(null, at.x, at.y, at.z, 3.0F, Level.ExplosionInteraction.TNT);
        helper.runAfterDelay(2, () -> {
            check(helper, !helper.getBlockState(pos).is(ModWoods.CHAIRS.get("oak").get()), "the chair is gone");
            int blocks = 0;
            for (BlockPos p : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(6, 3, 6)))) {
                if (helper.getLevel().getBlockState(p).is(Blocks.CARPET.pick(DyeColor.YELLOW))) {
                    blocks++;
                }
            }
            check(helper, blocks == 0, "no carpet block left: " + blocks);
            check(helper, lying(helper, Items.CARPET.pick(DyeColor.YELLOW)) == 1, "one carpet dropped: " + lying(helper, Items.CARPET.pick(DyeColor.YELLOW)));
            check(helper, laid(helper, pos) == null, "nothing listed");
            helper.succeed();
        });
    }

    /** A sticky piston pulls a desk off its carpet: the carpet stays behind as a carpet block, the desk goes on bare. */
    private static void pulled(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos piston = new BlockPos(1, 1, 3);
        BlockPos head = piston.east();
        BlockPos pos = head.east();
        helper.setBlock(piston, Blocks.STICKY_PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(piston.west(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(4, () -> {
            check(helper, helper.getBlockState(head).is(Blocks.PISTON_HEAD), "the piston is out: " + helper.getBlockState(head));
            helper.setBlock(pos, Blocks.CARPET.pick(DyeColor.LIME));
            clickTop(helper, player, new ItemStack(ModWoods.DESK_ITEMS.get("oak").get()), pos);
            check(helper, helper.getBlockState(pos).is(ModWoods.DESKS.get("oak").get()) && laid(helper, pos) != null, "a desk on the carpet");
            helper.setBlock(piston.west(), Blocks.AIR);
            helper.runAfterDelay(4, () -> {
                check(helper, helper.getBlockState(head).is(ModWoods.DESKS.get("oak").get()), "the desk pulled: " + helper.getBlockState(head));
                check(helper, helper.getBlockState(pos).is(Blocks.CARPET.pick(DyeColor.LIME)), "the carpet stays behind: " + helper.getBlockState(pos));
                check(helper, laid(helper, pos) == null && laid(helper, head) == null, "nothing listed");
                check(helper, lying(helper, Items.CARPET.pick(DyeColor.LIME)) == 0, "no carpet dropped as well");
                helper.succeed();
            });
        });
    }

    /** A piston pushing a desk off its carpet comes into the carpet's square: the carpet drops, as vanilla's would. */
    private static void pushed(GameTestHelper helper) {
        ServerPlayer player = MockPlayers.inLevel(helper, GameType.SURVIVAL);
        BlockPos piston = new BlockPos(1, 1, 3);
        BlockPos pos = piston.east();
        helper.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(pos, Blocks.CARPET.pick(DyeColor.CYAN));
        clickTop(helper, player, new ItemStack(ModWoods.DESK_ITEMS.get("oak").get()), pos);
        check(helper, laid(helper, pos) != null, "a desk on the carpet");
        helper.setBlock(piston.west(), Blocks.REDSTONE_BLOCK);
        helper.runAfterDelay(4, () -> {
            check(helper, helper.getBlockState(pos.east()).is(ModWoods.DESKS.get("oak").get()), "the desk pushed: " + helper.getBlockState(pos.east()));
            check(helper, helper.getBlockState(pos).is(Blocks.PISTON_HEAD), "the head in the carpet's square: " + helper.getBlockState(pos));
            check(helper, lying(helper, Items.CARPET.pick(DyeColor.CYAN)) == 1, "the carpet dropped: " + lying(helper, Items.CARPET.pick(DyeColor.CYAN)));
            check(helper, laid(helper, pos) == null && laid(helper, pos.east()) == null, "nothing listed");
            helper.succeed();
        });
    }
}
