package dev.nookworks.gametest;

import static dev.nookworks.gametest.MachineTests.placeByHand;
import static dev.nookworks.gametest.NookworksGameTests.check;
import static dev.nookworks.gametest.NookworksGameTests.test;

import java.util.ArrayList;
import java.util.List;

import dev.nookworks.Nookworks;
import dev.nookworks.block.MachineBellBlock;
import dev.nookworks.block.entity.Named;
import dev.nookworks.machine.MachineAlerts;
import dev.nookworks.machine.MachineStatus;
import dev.nookworks.mercury.DistillerBlockEntity;
import dev.nookworks.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.nookworks.port.test.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Nameable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** What the user settled on 2026-12-14: a machine keeps the name it was given; a Machine Bell hears the Distiller at its tower. */
final class MachineNameTests {
    private MachineNameTests() {}

    static void register() {
        test("a_machine_named_at_an_anvil_keeps_its_name_set_down_and_taken_up", MachineNameTests::namesKept);
        test("a_machine_bell_by_the_column_or_the_condenser_hears_the_distiller", MachineNameTests::bellByTower);
    }

    /**
     * Every block of ours with a screen or a readout of its own ({@link Named}) goes by the name its item had, says so to
     * its screen, and has it on its item again when broken; one with no name drops plain, so it stacks with a new one.
     */
    private static void namesKept(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        BlockPos at = new BlockPos(3, 2, 3);
        Component given = Component.literal("Ores");
        int seen = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            if (!id.startsWith(Nookworks.MODID + ":") || !(block instanceof EntityBlock entity) || block.asItem() == Items.AIR
                    || !(entity.newBlockEntity(helper.absolutePos(at), block.defaultBlockState()) instanceof Named)) {
                continue;
            }
            seen++;
            for (boolean named : new boolean[] {true, false}) {
                for (BlockPos p : BlockPos.betweenClosed(at, at.above(2))) {
                    helper.setBlock(p, Blocks.AIR);
                }
                helper.setBlock(at.below(), Blocks.STONE);
                ItemStack stack = new ItemStack(block);
                if (named) {
                    stack.set(DataComponents.CUSTOM_NAME, given);
                }
                placeByHand(helper, stack, at);
                BlockEntity set = helper.getLevel().getBlockEntity(helper.absolutePos(at));
                BlockState state = helper.getBlockState(at);
                if (!state.is(block) || !(set instanceof Nameable machine)) {
                    problems.add(id + " was not set down: " + state);
                    break;
                }
                Component own = named ? given : block.getName();
                if (!machine.getName().equals(own) || !machine.getDisplayName().equals(own) || machine.hasCustomName() != named) {
                    problems.add(id + " goes by " + machine.getName().getString() + " / " + machine.getDisplayName().getString());
                }
                List<ItemStack> drops = Block.getDrops(state, helper.getLevel(), helper.absolutePos(at), set, null, ItemStack.EMPTY);
                ItemStack back = drops.stream().filter(s -> s.is(block.asItem())).findFirst().orElse(ItemStack.EMPTY);
                if (back.isEmpty() && block.getLootTable() != net.minecraft.world.level.storage.loot.BuiltInLootTables.EMPTY) {
                    problems.add(id + " dropped " + drops);
                } else if (!back.isEmpty() && !java.util.Objects.equals(back.get(DataComponents.CUSTOM_NAME), named ? given : null)) {
                    problems.add(id + " dropped with the name " + back.get(DataComponents.CUSTOM_NAME));
                }
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(at, at.above(2))) {
            helper.setBlock(p, Blocks.AIR);
        }
        check(helper, seen >= 30, "the machines were looked at: " + seen);
        check(helper, problems.isEmpty(), String.join(" | ", problems));
        helper.succeed();
    }

    /**
     * A Machine Bell beside a Distillation Column or the Condenser of a whole Vacuum Distiller hears the Distiller stop,
     * as one beside its base does. A tower half built, or a column on another machine, is nobody's.
     */
    private static void bellByTower(GameTestHelper helper) {
        BlockPos base = new BlockPos(2, 1, 2);
        helper.setBlock(base, ModBlocks.DISTILLER.get());
        helper.setBlock(base.above(), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(base.above(2), ModBlocks.DISTILLATION_COLUMN.get());
        helper.setBlock(base.above(3), ModBlocks.CONDENSER.get());
        BlockPos other = new BlockPos(5, 1, 5);
        helper.setBlock(other, ModBlocks.CRUSHER.get());
        helper.setBlock(other.above(), ModBlocks.DISTILLATION_COLUMN.get());
        DistillerBlockEntity machine = helper.getBlockEntity(base, DistillerBlockEntity.class);
        for (int up = 0; up <= DistillerBlockEntity.COLUMN_SECTIONS + 1; up++) {
            check(helper, MachineAlerts.at(helper.getLevel(), helper.absolutePos(base.above(up))) == machine, "the Distiller's own, " + up + " up");
        }
        helper.setBlock(base.above(4), ModBlocks.DISTILLATION_COLUMN.get());
        check(helper, MachineAlerts.at(helper.getLevel(), helper.absolutePos(base.above(4))) == null, "one set over its Condenser is not");
        check(helper, MachineAlerts.at(helper.getLevel(), helper.absolutePos(other.above())) == null, "nor one on a Crusher");
        helper.setBlock(base.above(4), Blocks.AIR);
        machine.setItem(0, new ItemStack(dev.nookworks.registry.ModItems.IRON_AMALGAM.get()));
        helper.runAfterDelay(5, () -> {
            check(helper, machine.guiStatus() == MachineStatus.NO_POWER, "it stands for want of power: " + machine.guiStatus());
            for (int up = 0; up <= 3; up++) {
                check(helper, MachineBellBlock.machineStopped(helper.getLevel(), helper.absolutePos(base.above(up).east())), "heard " + up + " up");
            }
            helper.setBlock(base.above(3), Blocks.AIR);
            check(helper, !MachineBellBlock.machineStopped(helper.getLevel(), helper.absolutePos(base.above(2).east())),
                    "a tower with its Condenser gone is told of at its base alone");
            helper.succeed();
        });
    }
}
