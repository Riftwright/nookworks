package dev.nookworks.decor;

import java.util.ArrayList;
import java.util.Map;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.Nookworks;
import dev.nookworks.feature.Permission;
import dev.nookworks.item.WoolShearsItem;
import dev.nookworks.registry.ModDataComponents;
import dev.nookworks.registry.ModItems;
import dev.nookworks.registry.ModSounds;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.minecraft.world.entity.LivingEntity;

/**
 * Cut Flowers (the user, 2026-12-01): the Fine Shears used on a planted flower - any of #minecraft:flowers - cut a Cut
 * Flower from it, to stand in a vase ({@link Vases}). How many a flower gives is its own, by how it looks
 * ({@link #cuts}): one bloom one, a rose bush four. The last one cut, the plant is gone, nothing left of it; one cut
 * from at least once gives nothing when broken, whatever breaks it, so what was cut is not had twice. Until then it
 * grows back what was cut, one {@link #REGROW} after another, and bone meal brings one back at once; whole again, bone
 * meal on it does what it does in vanilla (a tall flower gives one more; a small one takes none).
 * <p>
 * Three kinds go their own way. Pink petals (and in 26.3 wildflowers) give one for each cluster of theirs, the bed one smaller,
 * gone with the last: nothing to remember, and what is left drops as ever. Cherry and flowering azalea leaves give a
 * sprig or two and stay the leaves they are, growing them back; they drop as leaves do.
 * <p>
 * What a flower gave and when is kept by where it stands, in a chunk attachment ({@link #CUT}), with the flower it was:
 * a different block there later is not it.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class CutFlowers {
    /** How far a cut flower's stem can be cut back in a vase. */
    public static final int MAX_STEM_CUT = 2;
    /** How long a flower takes to grow back one cut: half a day. */
    public static final int REGROW = 12000;

    /** How many a flower gives, by its look; the rest of #minecraft:flowers give one, a two-block-tall one two. */
    private static final Map<Block, Integer> CUTS = Map.ofEntries(
            Map.entry(Blocks.BLUE_ORCHID, 2), Map.entry(Blocks.AZURE_BLUET, 2), Map.entry(Blocks.CORNFLOWER, 2),
            Map.entry(Blocks.SUNFLOWER, 1), Map.entry(Blocks.PITCHER_PLANT, 1),
            Map.entry(Blocks.LILAC, 3), Map.entry(Blocks.PEONY, 3), Map.entry(Blocks.ROSE_BUSH, 4),
            Map.entry(Blocks.FLOWERING_AZALEA, 3),
            Map.entry(Blocks.CHERRY_LEAVES, 2), Map.entry(Blocks.FLOWERING_AZALEA_LEAVES, 2));

    /** A flower cut from: which block, how many it has left to give, and when that last changed (the game's time). */
    public record Cut(ResourceLocation block, int left, long at) {
        static final Codec<Cut> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("block").forGetter(Cut::block),
                Codec.intRange(0, 64).fieldOf("left").forGetter(Cut::left),
                Codec.LONG.fieldOf("at").forGetter(Cut::at)
        ).apply(i, Cut::new));
    }

    record Entry(long pos, Cut cut) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
                Cut.CODEC.fieldOf("cut").forGetter(Entry::cut)
        ).apply(i, Entry::new));
    }

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, Nookworks.MODID);

    private static final MapCodec<Long2ObjectOpenHashMap<Cut>> MAP_CODEC = Entry.CODEC.listOf().fieldOf("flowers").xmap(list -> {
        Long2ObjectOpenHashMap<Cut> map = new Long2ObjectOpenHashMap<>();
        list.forEach(entry -> map.put(entry.pos(), entry.cut()));
        return map;
    }, map -> {
        java.util.List<Entry> list = new ArrayList<>();
        map.long2ObjectEntrySet().forEach(e -> list.add(new Entry(e.getLongKey(), e.getValue())));
        return list;
    });

    /** Saved with the chunk; only the server cuts and grows them, so the client never needs it. Replaced, never changed in place. */
    public static final Supplier<AttachmentType<Long2ObjectOpenHashMap<Cut>>> CUT = ATTACHMENT_TYPES.register("cut_flowers",
            () -> AttachmentType.builder(() -> new Long2ObjectOpenHashMap<Cut>()).serialize(MAP_CODEC.codec(), map -> !map.isEmpty()).build());

    private CutFlowers() {}

    // ---- the item ----

    /** A Cut Flower of {@code flower}, fresh, its stem whole. */
    public static ItemStack of(Item flower) {
        ItemStack stack = new ItemStack(ModItems.CUT_FLOWER.get());
        stack.set(ModDataComponents.FLOWER.get(), BuiltInRegistries.ITEM.getKey(flower));
        return stack;
    }

    /** A Cut Flower of each flower there is (#minecraft:flowers): as the creative tab and JEI list them. */
    public static java.util.List<ItemStack> all() {
        java.util.List<ItemStack> all = new ArrayList<>();
        BuiltInRegistries.ITEM.getTag(net.minecraft.tags.ItemTags.FLOWERS)
                .ifPresent(flowers -> flowers.forEach(flower -> all.add(of(flower.value()))));
        return all;
    }

    /** The flower {@code stack} (a Cut Flower) was cut from; null when it says none, or that one is not in the game. */
    public static @Nullable Item flowerOf(ItemStack stack) {
        ResourceLocation id = stack.get(ModDataComponents.FLOWER.get());
        Item item = id == null ? null : BuiltInRegistries.ITEM.get(id);
        return item == null || item == Items.AIR ? null : item;
    }

    /** How far the stem of {@code stack} (a cut flower or a twig) has been cut back, 0 to {@link #MAX_STEM_CUT}. */
    public static int stemCut(ItemStack stack) {
        return stack.isEmpty() ? 0 : Math.max(0, Math.min(MAX_STEM_CUT, stack.getOrDefault(ModDataComponents.STEM_CUT.get(), 0)));
    }

    // ---- planted flowers ----

    /** Whether the Fine Shears cut flowers from {@code state}. */
    public static boolean cuttable(BlockState state) {
        return state.is(BlockTags.FLOWERS) && state.getBlock().asItem() != Items.AIR;
    }

    /** A bed of clusters: one cut a cluster, the bed one smaller. */
    static boolean bed(BlockState state) {
        return state.getBlock() instanceof PinkPetalsBlock && state.hasProperty(PinkPetalsBlock.AMOUNT);
    }

    /** Leaves that give sprigs and stay leaves. */
    static boolean leaves(BlockState state) {
        return state.is(BlockTags.LEAVES);
    }

    /** How many {@code state} gives when whole. */
    public static int cuts(BlockState state) {
        if (bed(state)) {
            return state.getValue(PinkPetalsBlock.AMOUNT);
        }
        Integer cuts = CUTS.get(state.getBlock());
        return cuts != null ? cuts : state.getBlock() instanceof DoublePlantBlock ? 2 : 1;
    }

    /**
     * Where a flower is kept by: the lower half of a tall one. A top half with no foot of its own under it (set by a
     * command or another mod) is kept by itself, never by the block it stands on (r26: that block was cut, and broken).
     */
    static BlockPos root(BlockGetter level, BlockState state, BlockPos pos) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            BlockState below = level.getBlockState(pos.below());
            if (below.is(state.getBlock()) && below.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                    && below.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
                return pos.below();
            }
        }
        return pos;
    }

    /**
     * What {@code cut} has come to by {@code now}: what grew back since, and when the next began to grow - what had
     * grown toward it is kept, so a cut or bone meal does not throw away half a day's growing (r26).
     */
    private static Cut grown(Cut cut, int max, long now) {
        long since = Math.max(0, now - cut.at());
        int left = (int) Math.min(max, cut.left() + since / REGROW);
        return new Cut(cut.block(), left, left >= max ? now : now - since % REGROW);
    }

    private static Long2ObjectOpenHashMap<Cut> cuts(Level level, BlockPos pos) {
        LevelChunk chunk = level.getChunkAt(pos);
        return chunk.hasData(CUT) ? chunk.getData(CUT) : new Long2ObjectOpenHashMap<>();
    }

    /** What is kept of the flower {@code block} at {@code root}, or null when it was never cut from (or that was another). */
    static @Nullable Cut cutOf(Level level, BlockPos root, Block block) {
        Cut cut = cuts(level, root).get(root.asLong());
        return cut != null && cut.block().equals(BuiltInRegistries.BLOCK.getKey(block)) ? cut : null;
    }

    /** Keeps {@code cut} for the flower at {@code root} (null: forgets it). Public for the tests, which set a cut back in time. */
    public static void keep(Level level, BlockPos root, @Nullable Cut cut) {
        LevelChunk chunk = level.getChunkAt(root);
        Long2ObjectOpenHashMap<Cut> current = cuts(level, root);
        if (cut == null && !current.containsKey(root.asLong())) {
            return;
        }
        Long2ObjectOpenHashMap<Cut> next = new Long2ObjectOpenHashMap<>(current);
        if (cut == null) {
            next.remove(root.asLong());
        } else {
            next.put(root.asLong(), cut);
        }
        chunk.setData(CUT, next);
    }

    /** How many the flower at {@code pos} has to give now: what it had left, and what has grown back since. */
    public static int left(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!cuttable(state)) {
            return 0;
        }
        if (bed(state)) {
            return state.getValue(PinkPetalsBlock.AMOUNT);
        }
        BlockPos root = root(level, state, pos);
        BlockState whole = level.getBlockState(root);
        Cut cut = cutOf(level, root, whole.getBlock());
        int max = cuts(whole);
        return cut == null ? max : grown(cut, max, level.getGameTime()).left();
    }

    /** Whether the flower at {@code pos} was ever cut from (so it gives nothing broken). */
    public static boolean everCut(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos root = root(level, state, pos);
        return cutOf(level, root, level.getBlockState(root).getBlock()) != null;
    }

    /** What is kept of the flower standing at {@code pos} (its foot), or null when it was never cut from. */
    public static @Nullable Cut cutAt(Level level, BlockPos pos) {
        return cutOf(level, pos, level.getBlockState(pos).getBlock());
    }

    /** Whether this world has Cut Flowers (they are the garden's; the Fine Shears are a part of their own). */
    private static boolean had() {
        return dev.nookworks.feature.Features.enabled(dev.nookworks.registry.ModItems.CUT_FLOWER.get());
    }

    /**
     * Cuts a Cut Flower from the flower at {@code pos} with {@code shears} (by {@code player}, or a dispenser with none),
     * at its {@code face}, if it has one to give: it drops there, and the plant gives one less, gone with the last. The
     * shears are not worn here. False when there was nothing to cut. From leaves, a whole block, the sprig comes out of
     * the face cut at (r26: dropped inside them, it rose up through the crown and landed on top of the tree). Nor in a
     * world that leaves Cut Flowers out, with the garden.
     */
    public static boolean cut(ServerLevel level, BlockPos pos, @Nullable Player player, Direction face) {
        BlockState state = level.getBlockState(pos);
        if (!had() || !cuttable(state) || left(level, pos) <= 0) {
            return false;
        }
        BlockPos root = root(level, state, pos);
        BlockState whole = level.getBlockState(root);
        ItemStack sprig = of(whole.getBlock().asItem());
        if (state.isCollisionShapeFullBlock(level, pos)) {
            Block.popResourceFromFace(level, pos, face, sprig);
        } else {
            Block.popResource(level, pos, sprig);
        }
        level.playSound(null, pos, ModSounds.PLANT_SNIP.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
        level.gameEvent(player, GameEvent.SHEAR, pos);
        if (bed(whole)) {
            int amount = whole.getValue(PinkPetalsBlock.AMOUNT);
            if (amount > 1) {
                level.setBlock(root, whole.setValue(PinkPetalsBlock.AMOUNT, amount - 1), Block.UPDATE_ALL);
            } else {
                level.destroyBlock(root, false, player);
            }
            return true;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(whole.getBlock());
        int max = cuts(whole);
        Cut was = cutOf(level, root, whole.getBlock());
        Cut now = was == null ? new Cut(id, max, level.getGameTime()) : grown(was, max, level.getGameTime());
        int left = now.left() - 1;
        if (left <= 0 && !leaves(whole)) {
            keep(level, root, null);
            level.destroyBlock(root, false, player); // the last one: nothing of it left (a tall one's top goes with its foot)
        } else {
            keep(level, root, new Cut(id, left, now.at()));
        }
        return true;
    }

    /**
     * The Fine Shears used on a planted flower cut one from it. Low, as the vines' cut is: a claim mod listening at the
     * usual priority is heard first, and the cut may take the plant away, so it is asked as a break. Not for a spectator,
     * nor in adventure mode.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        ItemStack held = event.getItemStack();
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        Player player = event.getEntity();
        if (!(held.getItem() instanceof WoolShearsItem) || !had() || !cuttable(level.getBlockState(pos))) {
            return;
        }
        if (player.isSpectator() || !player.mayUseItemAt(pos, event.getHitVec().getDirection(), held) || !level.mayInteract(player, pos)) {
            return;
        }
        event.setCanceled(true);
        if (!(level instanceof ServerLevel server)) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        if (!Permission.mayBreak(server, pos, player) || !cut(server, pos, player, event.getHitVec().getDirection())) {
            event.setCancellationResult(InteractionResult.CONSUME); // nothing to cut: still the end of the click
            return;
        }
        held.hurtAndBreak(1, player, LivingEntity.getSlotForHand(event.getHand()));
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    /**
     * Bone meal on a flower cut from brings one cut back, cherry and flowering azalea leaves a sprig; on one whole (or
     * never cut), vanilla's. Beds are vanilla's always (a bed fills with bone meal as it does).
     */
    @SubscribeEvent
    static void onBonemeal(BonemealEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !cuttable(event.getState()) || bed(event.getState())) {
            return;
        }
        BlockPos root = root(level, event.getState(), event.getPos());
        BlockState whole = level.getBlockState(root);
        Cut cut = cutOf(level, root, whole.getBlock());
        if (cut == null) {
            return;
        }
        int max = cuts(whole);
        Cut now = grown(cut, max, level.getGameTime());
        if (now.left() >= max) {
            return;
        }
        keep(level, root, new Cut(cut.block(), now.left() + 1, now.at()));
        event.getStack().consume(1, event.getPlayer());
        event.setSuccessful(true);
        event.setCanceled(true);
    }

    /**
     * A flower cut from gives nothing when it breaks, however it breaks (by hand, water, a piston, an explosion): what it
     * gave was cut already. Leaves drop as leaves, a bed what is left of it. A tall flower's two halves break one after
     * the other, either first: each half's drops go, and what was kept of it goes with its foot (r26: forgotten with the
     * top half, broken first by a player at eye level, the foot after it dropped the whole bush).
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onDrops(BlockDropsEvent event) {
        BlockState state = event.getState();
        if (!cuttable(state) || bed(state)) {
            return;
        }
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        if (leaves(state)) {
            keep(level, pos, null); // what was cut of leaves goes with them (it piled up in the chunk)
            return;
        }
        BlockPos root = root(level, state, pos);
        if (cutOf(level, root, state.getBlock()) == null) {
            return;
        }
        Item flower = state.getBlock().asItem();
        event.getDrops().removeIf(drop -> drop.getItem().is(flower));
        if (root.equals(pos)) {
            keep(level, root, null);
        }
    }

    /** Broken in creative, where nothing drops (so {@link #onDrops} never hears of it), what was kept of it goes too. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onBreak(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (event.isCanceled() || Permission.asking() || !(event.getLevel() instanceof Level level) || level.isClientSide()
                || !event.getPlayer().getAbilities().instabuild) {
            return;
        }
        BlockState state = event.getState();
        if (cuttable(state) && !bed(state)) {
            keep(level, leaves(state) ? event.getPos() : root(level, state, event.getPos()), null);
        }
    }

    /** 26.3's {@code shouldAffectBlocklikeEntities}: whether a blast breaks blocks, not only works them (a Wind Charge). */
    private static boolean breaks(net.minecraft.world.level.Explosion.BlockInteraction interaction) {
        return interaction == net.minecraft.world.level.Explosion.BlockInteraction.DESTROY
                || interaction == net.minecraft.world.level.Explosion.BlockInteraction.DESTROY_WITH_DECAY;
    }

    /**
     * An explosion's drops are not the block's own breaking (no {@link BlockDropsEvent}): a flower cut from in its way is
     * broken here instead, as anything else breaks it, so it drops nothing and is forgotten (r26: a creeper in a garden
     * of cut roses gave the bushes back).
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !breaks(event.getExplosion().getBlockInteraction())) {
            return; // (the blocks it reaches are listed for a Wind Charge too, which breaks none of them)
        }
        event.getAffectedBlocks().removeIf(pos -> {
            BlockState state = level.getBlockState(pos);
            if (!cuttable(state) || bed(state) || leaves(state) || cutOf(level, root(level, state, pos), state.getBlock()) == null) {
                return false;
            }
            level.destroyBlock(pos, true);
            return true;
        });
    }

    /** A flower set down where one was cut from is a new one, whole. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!event.isCanceled() && event.getLevel() instanceof Level level && !level.isClientSide() && !Permission.asking()) {
            keep(level, root(level, event.getPlacedBlock(), event.getPos()), null);
        }
    }
}
