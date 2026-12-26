package dev.nookworks.machine;

import java.util.Locale;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A machine's status in words: what its screen says, and Jade beside it. */
public final class MachineStatusText {
    private MachineStatusText() {}

    public static Component line(MachineInfo machine) {
        return line(machine.layout(), machine.guiStatus(), machine.guiProgress(), machine.guiProgressMax(), machine.guiExtra(),
                () -> machine.slots().getItem(0));
    }

    /** {@code charge} is what lies in the machine's first slot, {@code extra} its own number ({@link MachineInfo#guiExtra}). */
    public static Component line(MachineLayout layout, MachineStatus status, int progress, int progressMax, int extra, Supplier<ItemStack> charge) {
        if (layout == MachineLayout.BARTER_TERMINAL && (status == MachineStatus.RUNNING || status == MachineStatus.IDLE
                || status == MachineStatus.CROWDED)) {
            // how many piglins the room holds, of how many it takes
            return Component.translatable("gui.nookworks.machine.status.barter_terminal." + status.name().toLowerCase(Locale.ROOT),
                    extra & 0xFFFF, extra >>> 16);
        }
        if (status == MachineStatus.RUNNING && layout.gauge() == MachineLayout.Gauge.ARROW && progressMax > 0) {
            return Component.translatable("gui.nookworks.machine.running_percent", MachineTuning.percent(progress, progressMax));
        }
        if (status == MachineStatus.NO_MERCURY && layout == MachineLayout.ELECTROLYTIC_CELL) {
            // How much it wants standing in it; that a run loses only a little of that is told on hovering (MachineScreen).
            return Component.translatable("gui.nookworks.machine.status.no_mercury.cell",
                    Math.max(ElectrolyticCellBlockEntity.MERCURY_NEEDED, mercuryARun(charge.get())));
        }
        return Component.translatable(status.translationKey());
    }

    /** In an Electrolytic Cell: what a run of {@code charge} uses up of the mercury. */
    public static int mercuryARun(ItemStack charge) {
        var recipe = Electrolysis.of(charge);
        return recipe == null ? 0 : recipe.mercury();
    }
}
