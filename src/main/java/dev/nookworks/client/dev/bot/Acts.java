package dev.nookworks.client.dev.bot;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The walker's clicks, each made as the game makes a person's: breaking a block by holding the attack key on it (the
 * game's own {@code continueDestroyBlock}, with the arm swinging), a block used or set down with a right click on a face,
 * a mob struck. The view is turned to what is clicked first: what the walker does, it is seen doing.
 */
final class Acts {
    private Acts() {}

    /** The point of the block it sees best from the eyes, and the face that point is on. */
    record Aim(Vec3 point, Direction face) {}

    /** Where to aim at a block: the face the eyes see (a ray to its middle), else the face turned toward the eyes. */
    static Aim aimAt(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        BlockHitResult hit = player.level().clip(new ClipContext(eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) {
            return new Aim(hit.getLocation(), hit.getDirection());
        }
        Direction face = Direction.getApproximateNearest(eye.x - center.x, eye.y - center.y, eye.z - center.z);
        return new Aim(center.add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5), face);
    }

    /**
     * A point for the model's hands to aim at on the block, the crosshair on it with room round it: of a 7x7 grid on each
     * face turned to the eyes, the seen points (the eyes' ray meets this block there), the one with the most seen
     * neighbours - the middle of what is seen - and of those the nearest the face's middle. Null if no point is seen.
     * aimAt's point will not do for the model: the ray to the block's middle can meet the face at its very edge (over
     * the head, 0.06 of a block above the block under it), and a step left the body a little past its cell's middle,
     * the ray met the block in front first and the point fell back to the face turned to the eyes - the underside, hidden
     * by that block. Stopping a degree short, or on that point, the model had the crosshair on the block below, and its
     * press did not count: the top middle and top right of each tunnel step fell to the walker's hands 11 times in 12
     * (stage D). The script's own hands strike within 20 degrees and do not care.
     */
    static @Nullable Vec3 handsPoint(LocalPlayer player, BlockPos pos) {
        Vec3 eye = player.getEyePosition();
        Vec3 c = Vec3.atCenterOf(pos);
        Vec3 best = null;
        int bestScore = -1;
        double bestOff = 0.0;
        for (Direction f : Direction.values()) {
            Vec3 mid = c.add(f.getStepX() * 0.5, f.getStepY() * 0.5, f.getStepZ() * 0.5);
            if (eye.subtract(mid).dot(new Vec3(f.getStepX(), f.getStepY(), f.getStepZ())) <= 0.02) {
                continue; // turned away from the eyes
            }
            Direction.Axis ax = f.getAxis();
            boolean[][] seen = new boolean[7][7];
            Vec3[][] pts = new Vec3[7][7];
            for (int i = 0; i < 7; i++) {
                for (int j = 0; j < 7; j++) {
                    double u = (i + 0.5) / 7.0 - 0.5;
                    double v = (j + 0.5) / 7.0 - 0.5;
                    Vec3 q = switch (ax) {
                        case X -> mid.add(0.0, u, v);
                        case Y -> mid.add(u, 0.0, v);
                        case Z -> mid.add(u, v, 0.0);
                    };
                    pts[i][j] = q;
                    Vec3 in = q.subtract(f.getStepX() * 0.05, f.getStepY() * 0.05, f.getStepZ() * 0.05);
                    BlockHitResult hit = player.level().clip(new ClipContext(eye, in, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                    seen[i][j] = hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
                }
            }
            for (int i = 0; i < 7; i++) {
                for (int j = 0; j < 7; j++) {
                    if (!seen[i][j]) {
                        continue;
                    }
                    int score = 0;
                    for (int di = -2; di <= 2; di++) {
                        for (int dj = -2; dj <= 2; dj++) {
                            int a = i + di;
                            int b = j + dj;
                            score += a >= 0 && a < 7 && b >= 0 && b < 7 && seen[a][b] ? 1 : 0;
                        }
                    }
                    double off = pts[i][j].distanceToSqr(mid);
                    if (score > bestScore || score == bestScore && off < bestOff) {
                        best = pts[i][j];
                        bestScore = score;
                        bestOff = off;
                    }
                }
            }
        }
        return best;
    }

    /** Whether the eyes reach the point (the player's block reach, a little short of it). */
    static boolean inReach(LocalPlayer player, Vec3 point) {
        double reach = player.blockInteractionRange() - 0.15;
        return player.getEyePosition().distanceToSqr(point) <= reach * reach;
    }

    /** A right click on the block's face at {@code hit}, with what is in the hand. */
    static InteractionResult useOn(Minecraft mc, BlockPos pos, Direction face, Vec3 hit) {
        InteractionResult result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, pos, false));
        if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
            swing(mc, false);
        }
        return result;
    }

    /** A right click in the air (eat, drink, throw, a bucket aimed at a block through the look). */
    static InteractionResult useItem(Minecraft mc) {
        return mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
    }

    /** The arm swung as the game swings it for a click: the held item's own attack or use animation. */
    static void swing(Minecraft mc, boolean attack) {
        var held = mc.player.getMainHandItem();
        mc.player.swing(InteractionHand.MAIN_HAND, attack ? held.getAttackAnimation() : held.getInteractAnimation(), false);
    }

    static void attack(Minecraft mc, Entity target) {
        mc.gameMode.attack(mc.player, target);
        swing(mc, true);
    }

    /**
     * Breaks one block: the best tool taken, the view turned to it, the attack key held on it until it goes. Ticked once
     * a tick; done when the cell is clear (a gravel column falling into the gap is broken in turn, up to a point).
     */
    static final class Breaker {
        final BlockPos pos;
        private int ticks;
        private int limit;
        private int refills;
        private boolean toolChosen;
        private net.minecraft.world.item.@Nullable Item tool;
        private @Nullable String failure;
        private String what = "";
        /** The block itself is wanted (mining), not just the way cleared: a plant with nothing to bump into counts as
         *  gone only once broken (mining short grass for seeds broke nothing, 2026-10-22). */
        private final boolean whole;
        private net.minecraft.world.level.block.@Nullable Block was;
        /** With the human hands: the hotbar slot of the tool (-1 the hand empty or as it is), whether the model's press
         *  has begun the dig (held from then until the block goes), and the ticks it has been waited for. */
        private int handSlot = -1;
        private boolean begun;
        private int waited;
        /** The model did not press in time: the walker's own hands finish this block. */
        private boolean ownHands;
        /** Ticks from the dig being due to its first blow (-1 none yet): the aim time, told in the "broke" event. */
        private int dueTicks;
        private int aimed = -1;
        /** Of the ticks waited for the model: its press, the crosshair on the block, the tool in hand, all three. */
        private @Nullable Vec3 handsAt;
        private @Nullable Vec3 handsFrom;
        private int pressTicks;
        private int onTicks;
        private int handTicks;
        private int allTicks;

        Breaker(BlockPos pos) {
            this(pos, false);
        }

        Breaker(BlockPos pos, boolean whole) {
            this.pos = pos;
            this.whole = whole;
        }

        @Nullable String failure() {
            return this.failure;
        }

        /** True when the block is gone (or the job failed: see {@link #failure}). */
        boolean tick(Minecraft mc, Controls controls) {
            LocalPlayer player = mc.player;
            BlockState state = player.level().getBlockState(this.pos);
            if (gone(player, state)) {
                if (this.ticks > 0) {
                    mc.gameMode.stopDestroyBlock();
                    Bot.event("broke", this.what + " at " + this.pos.toShortString() + " (aimed " + this.aimed + " ticks"
                            + (HumanHands.on() ? this.ownHands ? ", the walker's hands)" : ", the model's hands)" : ")"));
                }
                return true;
            }
            this.what = Bot.id(state.getBlock());
            if (this.toolChosen && this.tool != null && this.ticks > 5 && !player.getMainHandItem().is(this.tool)) {
                this.toolChosen = false; // the tool broke in the hand: another, and the time it takes worked out again
                this.ticks = 0;
            }
            boolean hands = HumanHands.on() && !this.ownHands;
            if (!this.toolChosen) {
                this.toolChosen = true;
                int tool = Inv.bestTool(player, state);
                this.tool = tool >= 0 ? player.getInventory().getItem(tool).getItem() : null;
                if (hands) {
                    // the tool to the hotbar; the model changes to it (people change by the wheel, and aim as they do)
                    this.handSlot = tool >= 0 ? Inv.toHotbar(mc, tool) : Inv.emptyHandSlot(player);
                } else if (tool >= 0) {
                    Inv.hold(mc, tool);
                } else {
                    Inv.select(mc, Inv.emptyHandSlot(player));
                }
                this.limit = (int) Math.min(2000, Inv.breakTicks(player, state, this.pos) * 2 + 60);
            }
            Aim aim = aimAt(player, this.pos);
            if (!inReach(player, aim.point())) {
                this.failure = "out of reach of " + this.pos.toShortString();
                return true;
            }
            this.dueTicks++;
            if (hands && this.handsTick(mc, player, controls, state, aim)) {
                return false;
            }
            controls.stopMoving();
            // a hammer in the hand (the best tool it has): held as for one block - by default, sneaking - or the 3x3
            // round the block goes too (a floor, a stair's step)
            boolean hammer = player.getMainHandItem().is(dev.nookworks.item.Hammers.TAG);
            boolean sneak = hammer && dev.nookworks.dev.bot.Stairs.sneakForOne(dev.nookworks.NookworksConfig.HAMMER_ACTIVATION.get());
            controls.sneak = sneak;
            controls.lookAt(player, aim.point());
            if (++this.ticks > this.limit) {
                this.failure = "could not break " + state.getBlock().getName().getString() + " at " + this.pos.toShortString();
                mc.gameMode.stopDestroyBlock();
                return true;
            }
            if (Controls.looking(player, aim.point(), 20.0F) && (!hammer || player.isShiftKeyDown() == sneak)) {
                if (this.aimed < 0) {
                    this.aimed = this.dueTicks - 1;
                }
                mc.gameMode.continueDestroyBlock(this.pos, aim.face());
                swing(mc, true);
            }
            return false;
        }

        /**
         * A tick of the dig through the model (stage D): it aims at the block's face, changes to the tool and presses when
         * it will. Its press begins the dig only with the crosshair on this block and the tool in the hand - the game is
         * told to break this block and no other, whatever is under the crosshair - and from then the dig is held until the
         * block goes (a tap must not leave it half broken), the view kept on it. A tick with no answer from the model holds
         * still (a dig begun goes on); after two seconds without a press the walker's own hands finish the block.
         */
        private boolean handsTick(Minecraft mc, LocalPlayer player, Controls controls, BlockState state, Aim aim) {
            boolean hammer = player.getMainHandItem().is(dev.nookworks.item.Hammers.TAG);
            boolean sneak = hammer && dev.nookworks.dev.bot.Stairs.sneakForOne(dev.nookworks.NookworksConfig.HAMMER_ACTIVATION.get());
            // the point found once from where it stands (again if it is moved: 7x7 rays a face)
            if (this.handsAt == null || this.handsFrom == null || this.handsFrom.distanceToSqr(player.getEyePosition()) > 0.04) {
                Vec3 seen = handsPoint(player, this.pos);
                this.handsAt = seen != null ? seen : aim.point();
                this.handsFrom = player.getEyePosition();
            }
            var act = HumanHands.aim(mc, player, controls, this.handsAt, true, false, this.handSlot, this.begun);
            controls.sneak = sneak;
            if (act == null) {
                // no answer this tick: the dig goes on if begun, none is begun without the model's press
                controls.stopMoving();
                if (this.begun) {
                    mc.gameMode.continueDestroyBlock(this.pos, aim.face());
                    swing(mc, true);
                    HumanHands.swungAt = player.tickCount;
                } else if (++this.waited > 40) {
                    // two seconds without an answer at all (the model gone, with the hands forced human): the walker's
                    // own hands, rather than standing at the block for good (stage E)
                    this.ownHands = true;
                    HumanHands.forced++;
                    this.toolChosen = false;
                    Bot.event("hands", "took over " + this.pos.toShortString() + ": no answer from the model");
                }
                return true;
            }
            if (++this.ticks > this.limit) {
                this.failure = "could not break " + state.getBlock().getName().getString() + " at " + this.pos.toShortString();
                mc.gameMode.stopDestroyBlock();
                return true;
            }
            boolean inHand = this.handSlot < 0 || player.getInventory().getSelectedSlot() == this.handSlot;
            if (!this.begun) {
                HumanHands.aimTicks++;
                boolean press = HumanHands.pressed(act, 0);
                boolean on = onBlock(player, this.pos);
                this.pressTicks += press ? 1 : 0;
                this.onTicks += on ? 1 : 0;
                this.handTicks += inHand ? 1 : 0;
                this.allTicks += press && on && inHand ? 1 : 0;
                if (press && inHand && on && (!hammer || player.isShiftKeyDown() == sneak)) {
                    this.begun = true;
                    this.aimed = this.dueTicks - 1;
                    HumanHands.clicks++;
                } else if (++this.waited > 40) {
                    this.ownHands = true; // (the walker's hands from the next tick: its tool, its aim, its dig)
                    HumanHands.forced++;
                    this.toolChosen = false;
                    // why the model's hands did not begin it, for the hands' own measures (stage D)
                    HitResult seen = player.pick(player.blockInteractionRange(), 1.0F, false);
                    Bot.event("hands", "took over " + this.pos.toShortString() + ": of 41 ticks pressed " + this.pressTicks + ", on the block "
                            + this.onTicks + ", the tool in hand " + this.handTicks + " (slot " + player.getInventory().getSelectedSlot() + " for "
                            + this.handSlot + "), all three " + this.allTicks + "; the crosshair on "
                            + (seen instanceof BlockHitResult bh && seen.getType() == HitResult.Type.BLOCK ? bh.getBlockPos().toShortString() : "nothing"));
                    return true;
                }
            }
            if (this.begun) {
                mc.gameMode.continueDestroyBlock(this.pos, aim.face());
                swing(mc, true);
                HumanHands.swungAt = player.tickCount;
            }
            return true;
        }

        /** Whether the crosshair is on this face of this block. */
        static boolean onFace(LocalPlayer player, BlockPos pos, Direction face) {
            HitResult hit = player.pick(player.blockInteractionRange(), 1.0F, false);
            return hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(pos) && b.getDirection() == face;
        }

        /** Whether the crosshair (the block the eyes' ray meets in reach) is on this block. */
        static boolean onBlock(LocalPlayer player, BlockPos pos) {
            HitResult hit = player.pick(player.blockInteractionRange(), 1.0F, false);
            return hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK && b.getBlockPos().equals(pos);
        }

        /** Whether the cell is clear for walking: nothing left of the block in the way. Gravel that fell in again counts. */
        boolean gone(LocalPlayer player, BlockState state) {
            if (this.whole) {
                if (this.was == null) {
                    this.was = state.getBlock();
                }
                if (state.isAir() || !state.is(this.was) && !(state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)) {
                    return true;
                }
                if (!state.getFluidState().isEmpty() && state.getCollisionShape(player.level(), this.pos).isEmpty() && state.canBeReplaced()) {
                    return true; // water came in where it was
                }
            }
            if (this.whole && !state.isAir() && state.getCollisionShape(player.level(), this.pos).isEmpty()) {
                return false; // a plant: broken, not walked through
            }
            if (state.isAir() || state.getCollisionShape(player.level(), this.pos).isEmpty() && !state.canBeReplaced() && state.getFluidState().isEmpty()) {
                return true;
            }
            if (state.canBeReplaced() && state.getCollisionShape(player.level(), this.pos).isEmpty()) {
                return true; // grass, snow layers: nothing in the way
            }
            if (this.ticks > 0 && this.refills < 8 && state.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) {
                this.refills++;
                this.toolChosen = false; // a new block fell in: start over on it
                this.ticks = 0;
            }
            return false;
        }
    }
}
