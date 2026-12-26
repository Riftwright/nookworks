package dev.nookworks.decor;

import java.util.function.Function;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.google.common.base.Suppliers;
import com.google.common.collect.BiMap;
import com.google.common.collect.HashBiMap;

import dev.nookworks.Nookworks;
import dev.nookworks.registry.ModBlocks;
import dev.nookworks.registry.ModSounds;
import dev.nookworks.rope.HeldClick;
import dev.nookworks.rope.HookBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Lanterns put out and lit again (the user, 2026-10-12: a lantern gone out, for builds, and for the If's ruins; the
 * copper ones too). Sneak and right-click a lantern, a soul lantern or any of the eight copper lanterns with an empty
 * hand and it goes out - standing or hanging, in water or not - into its unlit one, which gives no light; flint and
 * steel or a fire charge lights it again. The unlit one is vanilla's own lantern with cold, clouded glass over its
 * flame (blockstates/unlit_*lantern.json), so the two match - but for the unlit Lantern, which stands in the Soul
 * Lantern's dark frame (the user, 2026-11-14: its own orange one read as lit); a copper one keeps its weathering and
 * its wax either way. The same for one hung on a {@link HookBlock}, where the hook's state says which hangs there.
 */
@EventBusSubscriber(modid = Nookworks.MODID)
public final class Lanterns {
    private Lanterns() {}

    /** Each lantern and its unlit one. */
    private static final Supplier<BiMap<Block, Block>> UNLIT = Suppliers.memoize(() -> {
        BiMap<Block, Block> unlit = HashBiMap.create();
        unlit.put(Blocks.LANTERN, ModBlocks.UNLIT_LANTERN.get());
        unlit.put(Blocks.SOUL_LANTERN, ModBlocks.UNLIT_SOUL_LANTERN.get());
        ModBlocks.UNLIT_COPPER_LANTERNS.forEach((lit, out) -> unlit.put(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(lit)), out.get()));
        return unlit;
    });

    /** The unlit one of {@code lit}, or null when it is not a lantern of ours to put out. Public for tests. */
    public static @Nullable Block unlit(Block lit) {
        return UNLIT.get().get(lit);
    }

    /** The lantern {@code unlit} is when lit, or null when it is not an unlit lantern. Public for tests. */
    public static @Nullable Block lit(Block unlit) {
        return UNLIT.get().inverse().get(unlit);
    }

    /**
     * {@code state} with its lantern put out ({@code to} is {@link #unlit}) or lit ({@link #lit}): a lantern as it stands
     * or hangs, or the one on a Hook. Null when there is none there to put out, or to light.
     */
    private static @Nullable BlockState other(BlockState state, Function<Block, @Nullable Block> to) {
        if (state.getBlock() instanceof HookBlock) {
            return HookBlock.withLantern(state, to);
        }
        Block other = to.apply(state.getBlock());
        return other == null ? null : swap(state, other);
    }

    /** {@code to}'s default state with the hanging and waterlogged {@code from} had. */
    private static BlockState swap(BlockState from, Block to) {
        return to.defaultBlockState().setValue(LanternBlock.HANGING, from.getValue(LanternBlock.HANGING))
                .setValue(LanternBlock.WATERLOGGED, from.getValue(LanternBlock.WATERLOGGED));
    }

    /**
     * Putting a lantern out or lighting it changes the block, so neither is for a spectator or in adventure mode - as a
     * candle is put out only by a player who may build - and both are heard at low priority, after a claim mod (r15: a
     * spectator put lanterns out).
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();
        BlockPos pos = event.getPos();
        BlockState state = level.getBlockState(pos);
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        if (player.isSpectator() || !level.mayInteract(player, pos)) {
            return;
        }
        // put out only while the lights are a part of this world (a lantern put out before is lit again either way)
        BlockState out = dev.nookworks.feature.Features.enabled("lights") ? other(state, Lanterns::unlit) : null;
        if (out != null && event.getHand() == InteractionHand.MAIN_HAND && held.isEmpty() && player.isSecondaryUseActive()
                && player.mayBuild() && event.getUseBlock() != TriState.FALSE) {
            if (level instanceof ServerLevel server) {
                server.setBlock(pos, out, Block.UPDATE_ALL);
                server.playSound(null, pos, ModSounds.LIGHT_SNUFF.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                server.gameEvent(player, GameEvent.BLOCK_CHANGE, pos); // a sculk sensor hears it, as a candle put out
                boolean onHook = out.getBlock() instanceof HookBlock;
                Vec3 at = onHook ? out.getShape(level, pos).bounds().getCenter().add(Vec3.atLowerCornerOf(pos)) : Vec3.atCenterOf(pos);
                server.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 4, 0.1, 0.1, 0.1, 0.01);
                if (onHook) {
                    HeldClick.mark(player); // unlit, the same click would take it off the hook
                }
            }
            done(event);
            return;
        }
        BlockState in = other(state, Lanterns::lit);
        if (in != null && lighter(held) && event.getUseItem() != TriState.FALSE
                && event.getFace() != null && player.mayUseItemAt(pos.relative(event.getFace()), event.getFace(), held)) {
            if (level instanceof ServerLevel server) {
                server.setBlock(pos, in, Block.UPDATE_ALL);
                server.playSound(null, pos, useLighter(held, player, event.getHand()), SoundSource.BLOCKS, 1.0F, 1.0F);
                server.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
            }
            done(event);
        }
    }

    /**
     * A dispenser's flint and steel (or anything else asking a block to be lit, as NeoForge's fire-starting ability does)
     * lights an unlit lantern, as it lights a candle or a Sconce: vanilla's dispenser asks the block for its lit state,
     * and the unlit lanterns are vanilla's lantern class, which has none (the 2026-11-24 audit: the lantern stayed dark
     * and the flint and steel wore all the same).
     */
    @SubscribeEvent
    static void onToolModify(BlockEvent.BlockToolModificationEvent event) {
        if (event.getItemAbility() == ItemAbilities.FIRESTARTER_LIGHT) {
            BlockState in = other(event.getState(), Lanterns::lit);
            if (in != null) {
                event.setFinalState(in);
            }
        }
    }

    /**
     * Whether {@code held} lights a lantern: flint and steel, a fire charge, or another mod's fire starter (in
     * #c:tools/igniter, or with NeoForge's fire-starting ability, as a Sconce or an Oil Lamp is lit by them).
     */
    public static boolean lighter(ItemStack held) {
        return held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE) || held.is(Tags.Items.TOOLS_IGNITER)
                || held.canPerformAction(ItemAbilities.FIRESTARTER_LIGHT);
    }

    /** A {@link #lighter} used once - worn if it wears (with flint and steel's sound), else one used up (a fire charge's) - and its sound. */
    public static SoundEvent useLighter(ItemStack held, LivingEntity user, InteractionHand hand) {
        if (held.isDamageableItem()) {
            held.hurtAndBreak(1, user, hand);
            return ModSounds.LIGHT_STRIKE.get();
        }
        held.consume(1, user);
        return SoundEvents.FIRECHARGE_USE;
    }

    private static void done(PlayerInteractEvent.RightClickBlock event) {
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }
}
