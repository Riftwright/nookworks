package dev.nookworks.registry;

import java.util.function.Supplier;

import dev.nookworks.Nookworks;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The sounds of our own. Each is defined in assets/nookworks/sounds.json: most play the takes the user picked by ear on
 * 2026-12-26 (tools/sounds/picked.py), eleven are computed for the mod (tools/sounds/gen_sounds.py), and the rest play one
 * of vanilla's by its event (so no sound file of Mojang's is carried) at a volume and pitch of its own. A resource pack can
 * replace any. Each has a subtitle in every language.
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS = DeferredRegister.create(Registries.SOUND_EVENT, Nookworks.MODID);

    // what the machines sound of now and then while they work (MachineBlock#workSound), as vanilla's furnace crackles
    public static final Supplier<SoundEvent> GENERATOR_RUN = event("block.generator.run");
    public static final Supplier<SoundEvent> DIESEL_GENERATOR_RUN = event("block.diesel_generator.run");
    public static final Supplier<SoundEvent> CRUSHER_RUN = event("block.crusher.run");
    public static final Supplier<SoundEvent> STONE_MAKER_RUN = event("block.stone_maker.run");
    public static final Supplier<SoundEvent> ELECTRIC_FURNACE_RUN = event("block.electric_furnace.run");
    public static final Supplier<SoundEvent> LASER_RUN = event("block.laser.run");
    public static final Supplier<SoundEvent> RETORT_RUN = event("block.retort.run");
    public static final Supplier<SoundEvent> STIRRING_TANK_RUN = event("block.stirring_tank.run");
    public static final Supplier<SoundEvent> DISTILLER_RUN = event("block.distiller.run");
    public static final Supplier<SoundEvent> ELECTROLYTIC_CELL_RUN = event("block.electrolytic_cell.run");
    public static final Supplier<SoundEvent> WATER_PUMP_RUN = event("block.water_pump.run");
    public static final Supplier<SoundEvent> PRINTING_PRESS_RUN = event("block.printing_press.run");
    public static final Supplier<SoundEvent> COMPRESSOR_RUN = event("block.compressor.run");
    public static final Supplier<SoundEvent> RECYCLER_RUN = event("block.recycler.run");
    public static final Supplier<SoundEvent> BARTER_TERMINAL_RUN = event("block.barter_terminal.run");
    /** A Ventilation Fan's hum, now and then while it runs. */
    public static final Supplier<SoundEvent> VENTILATION_FAN_RUN = event("block.ventilation_fan.run");
    /** A Rice Polisher's crank turned: the grain rubbing on itself. */
    public static final Supplier<SoundEvent> RICE_POLISHER_TURN = event("block.rice_polisher.turn");
    /** A Repair Box taking a step of wear off what it mends. */
    public static final Supplier<SoundEvent> REPAIR_BOX_MEND = event("block.repair_box.mend");
    /** A Repair Box done with an item: its last wear taken off, a light ring of the anvil. */
    public static final Supplier<SoundEvent> REPAIR_BOX_DONE = event("block.repair_box.done");
    /** A die thrown, or knocked rolling. */
    public static final Supplier<SoundEvent> DICE_ROLL = event("block.dice.roll");
    /** Thin Chain tied to a post, let go of or cut, come down as its post goes, and rattled by something going through it. */
    public static final Supplier<SoundEvent> THIN_CHAIN_TIE = event("entity.thin_chain.tie");
    public static final Supplier<SoundEvent> THIN_CHAIN_UNTIE = event("entity.thin_chain.untie");
    public static final Supplier<SoundEvent> THIN_CHAIN_BREAK = event("entity.thin_chain.break");
    public static final Supplier<SoundEvent> THIN_CHAIN_RATTLE = event("entity.thin_chain.rattle");
    /** A Camera's shutter: a brass camera's heavy clack. */
    public static final Supplier<SoundEvent> CAMERA_SHUTTER = event("item.camera.shutter");
    /** A Punching Bag struck (louder and deeper the harder it is), stood up, hung on its chain, and taken down. */
    public static final Supplier<SoundEvent> PUNCHING_BAG_HIT = event("entity.punching_bag.hit");
    public static final Supplier<SoundEvent> PUNCHING_BAG_PLACE = event("entity.punching_bag.place");
    public static final Supplier<SoundEvent> PUNCHING_BAG_HANG = event("entity.punching_bag.hang");
    public static final Supplier<SoundEvent> PUNCHING_BAG_TAKE_DOWN = event("entity.punching_bag.take_down");
    /**
     * A Motor running and a Drive Wheel turning, each held on for as long as it does; a Spawner Controller at work, now and
     * then; a Trash Can taking something in, and the lava in it.
     */
    public static final Supplier<SoundEvent> MOTOR_RUN = event("block.motor.run");
    public static final Supplier<SoundEvent> DRIVE_WHEEL_TURN = event("block.drive_wheel.turn");
    public static final Supplier<SoundEvent> SPAWNER_CONTROLLER_RUN = event("block.spawner_controller.run");
    public static final Supplier<SoundEvent> TRASH_CAN_SWALLOW = event("block.trash_can.swallow");
    public static final Supplier<SoundEvent> TRASH_CAN_BURN = event("block.trash_can.burn");
    /** An Absorption Pad drinking from whoever stands on it: an orb picked up, the other way round - low and soft. */
    public static final Supplier<SoundEvent> ABSORPTION_PAD_DRAIN = event("block.absorption_pad.drain");
    /**
     * A Hand Quern's stone taken round, an Oil Press screwed down a turn, an Iron Pot frying and boiling, fat on a Grill's
     * coals, the Wrench's ratchet, the Oil Can's tin bottom.
     */
    public static final Supplier<SoundEvent> HAND_QUERN_TURN = event("block.hand_quern.turn");
    public static final Supplier<SoundEvent> OIL_PRESS_TURN = event("block.oil_press.turn");
    public static final Supplier<SoundEvent> IRON_POT_FRY = event("block.iron_pot.fry");
    public static final Supplier<SoundEvent> IRON_POT_BOIL = event("block.iron_pot.boil");
    public static final Supplier<SoundEvent> GRILL_SIZZLE = event("block.grill.sizzle");
    public static final Supplier<SoundEvent> WRENCH_TURN = event("item.wrench.turn");
    public static final Supplier<SoundEvent> OIL_CAN_SQUIRT = event("item.oil_can.squirt");
    /**
     * Sounds where there were none (the user, 2026-11-10: 「できそうなことはぜんぶやっていいよ」, of the sound session's survey):
     * a machine come to a stop it should be seen to (MachineAlerts), the Machine Bell ringing, a sorter sending something
     * on, a Wind Chime in the wind. (Sitting down had one too, until the user wanted none there, 2026-12-26.)
     */
    public static final Supplier<SoundEvent> MACHINE_STOP = event("block.machine.stop");
    public static final Supplier<SoundEvent> MACHINE_BELL_RING = event("block.machine_bell.ring");
    public static final Supplier<SoundEvent> SORTER_SORT = event("block.sorter.sort");
    public static final Supplier<SoundEvent> WIND_CHIME_CHIME = event("block.wind_chime.chime");

    // The kitchen's handling, a switch, the wand and the Magnet (the user, 2026-11-14, of the sound audit: a borrowed
    // vanilla sound reads as corner-cutting even where it is natural - 「新しく作ったほうがいいと思う」).
    /** A dish done in an Iron Pot or a Frying Pan. */
    public static final Supplier<SoundEvent> IRON_POT_DONE = event("block.iron_pot.done");
    /** An ingredient set into a pot or pan with nothing in it to splash or spit, or taken out again. */
    public static final Supplier<SoundEvent> IRON_POT_ADD = event("block.iron_pot.add");
    /** An ingredient dropped into a pot's water. */
    public static final Supplier<SoundEvent> IRON_POT_PLOP = event("block.iron_pot.plop");
    /** Food meeting hot oil, or a hot Grill. */
    public static final Supplier<SoundEvent> IRON_POT_SEAR = event("block.iron_pot.sear");
    /** A dish ladled out of a pot or pan into a bowl. */
    public static final Supplier<SoundEvent> IRON_POT_SERVE = event("block.iron_pot.serve");
    /** A Plate set down, or food set on one or taken off it. */
    public static final Supplier<SoundEvent> PLATE_CLINK = event("block.plate.clink");
    /** Wooden tableware - a Wooden Tray, a bowl - set down, taken up, or food set on it. */
    public static final Supplier<SoundEvent> TRAY_KNOCK = event("block.tray.knock");
    /** Dough set on a Wooden Tray. */
    public static final Supplier<SoundEvent> TRAY_DOUGH = event("block.tray.dough");
    /** Food set on a cold Grill, or taken off one. */
    public static final Supplier<SoundEvent> GRILL_PLACE = event("block.grill.place");
    /** A bottle set down on a block, or taken up. */
    public static final Supplier<SoundEvent> PLACED_BOTTLES_CLINK = event("block.placed_bottles.clink");
    /** An electric switch thrown: the Electric Stove's ring coming on or going off, a Ventilation Fan switched. */
    public static final Supplier<SoundEvent> SWITCH_CLICK = event("block.switch.click");
    /** A Building Wand marking a corner or changing its mode: heard by the one holding it alone. */
    public static final Supplier<SoundEvent> BUILDING_WAND_MARK = event("item.building_wand.mark");
    /** A Magnet switched on or off. */
    public static final Supplier<SoundEvent> MAGNET_SWITCH = event("item.magnet.switch");
    /** A Kitchen Tap's lever turned, on or off (a little higher on). */
    public static final Supplier<SoundEvent> KITCHEN_TAP_TURN = event("block.kitchen_tap.turn");
    /** A Gas Lamp's gas turned off or on: the Kitchen Tap's turn under a subtitle of its own (r27: it said "Kitchen Tap squeaks"). */
    public static final Supplier<SoundEvent> GAS_LAMP_TURN = event("block.gas_lamp.turn");
    /** A Kitchen Tap's stream while it pours: one file made to loop, held on by client/TapStream. */
    public static final Supplier<SoundEvent> KITCHEN_TAP_POUR = event("block.kitchen_tap.pour");

    // Vanilla's sounds were borrowed here, and given subtitles of their own first (r25: with subtitles on, a lift said
    // "Enderman teleports" and a die "Block breaking").
    /** A Valve, or an Experience Tank's tap, turned open or shut. */
    public static final Supplier<SoundEvent> VALVE_TURN = event("block.valve.turn");
    /** A metal lid lifted and let down: the Magnet Chest's, the Repair Box's. */
    public static final Supplier<SoundEvent> IRON_LID_OPEN = event("block.iron_lid.open");
    public static final Supplier<SoundEvent> IRON_LID_CLOSE = event("block.iron_lid.close");
    /** A die's corner striking as it tumbles, or a die thrown at an If mirror. */
    public static final Supplier<SoundEvent> DICE_CLACK = event("block.dice.clack");
    /** A Building Wand that can do nothing where it is used. */
    public static final Supplier<SoundEvent> BUILDING_WAND_FAIL = event("item.building_wand.fail");
    /** A Warp Anchor switched on or off by hand. */
    public static final Supplier<SoundEvent> WARP_ANCHOR_ON = event("block.warp_anchor.on");
    public static final Supplier<SoundEvent> WARP_ANCHOR_OFF = event("block.warp_anchor.off");
    /** The little bell on a Trading Counter, rung when its villager levels up. */
    public static final Supplier<SoundEvent> TRADING_COUNTER_BELL = event("block.trading_counter.bell");
    /** A Machine Bell's signal switched by hand. */
    public static final Supplier<SoundEvent> MACHINE_BELL_SWITCH = event("block.machine_bell.switch");
    /** A Nested Timer's pulse. */
    public static final Supplier<SoundEvent> NESTED_TIMER_TICK = event("block.nested_timer.tick");

    /** A Noodle Maker's roller turned by its crank. */
    public static final Supplier<SoundEvent> NOODLE_MAKER_TURN = event("block.noodle_maker.turn");
    /** A thing set into a hand machine, or taken out of it. */
    public static final Supplier<SoundEvent> MACHINE_PUT = event("block.machine.put");
    public static final Supplier<SoundEvent> MACHINE_TAKE = event("block.machine.take");
    /** Vegetables buried in a Nukadoko, and dug out. */
    public static final Supplier<SoundEvent> NUKADOKO_BURY = event("block.nukadoko.bury");
    public static final Supplier<SoundEvent> NUKADOKO_DIG = event("block.nukadoko.dig");
    /** A block sifted by hand. */
    public static final Supplier<SoundEvent> SIFTER_SIFT = event("block.sifter.sift");
    /** The oil of a seed pressed out running down. */
    public static final Supplier<SoundEvent> OIL_PRESS_DRIP = event("block.oil_press.drip");
    /** A gate to the If that will not open. */
    public static final Supplier<SoundEvent> IF_GATE_FAIL = event("block.if_gate.fail");
    /** A barrel fitted with a Storage Upgrade. */
    public static final Supplier<SoundEvent> STORAGE_UPGRADE_FIT = event("item.storage_upgrade.fit");

    // Where the code itself played one of vanilla's sounds, and the user picked one made for the scene (2026-12-26).
    /** A Crate opened and shut. */
    public static final Supplier<SoundEvent> CRATE_OPEN = event("block.crate.open");
    public static final Supplier<SoundEvent> CRATE_CLOSE = event("block.crate.close");
    /** A Storage Barrel, of any kind, opened and shut. */
    public static final Supplier<SoundEvent> STORAGE_BARREL_OPEN = event("block.storage_barrel.open");
    public static final Supplier<SoundEvent> STORAGE_BARREL_CLOSE = event("block.storage_barrel.close");
    /** A flame put out - a lantern's, a candle's, a Sconce's, an Oil Lamp's - and a lantern lit with flint and steel. */
    public static final Supplier<SoundEvent> LIGHT_SNUFF = event("block.light.snuff");
    public static final Supplier<SoundEvent> LIGHT_STRIKE = event("block.light.strike");
    /** A book laid on the others or stood beside a Bookend, and one taken back. */
    public static final Supplier<SoundEvent> PLACED_BOOKS_PUT = event("block.placed_books.put");
    public static final Supplier<SoundEvent> PLACED_BOOKS_TAKE = event("block.placed_books.take");
    /** Shears through a stem: a flower cut, a vine or a planter's plant trimmed. */
    public static final Supplier<SoundEvent> PLANT_SNIP = event("block.plant.snip");
    /** An axe's leaf gathering switched on or off. */
    public static final Supplier<SoundEvent> LEAF_GATHERING_SWITCH = event("item.leaf_gathering.switch");
    /** A Nook Dowsing Rod set to search, and its answer. */
    public static final Supplier<SoundEvent> DOWSING_ROD_SEARCH = event("item.nook_dowsing_rod.search");
    public static final Supplier<SoundEvent> DOWSING_ROD_ANSWER = event("item.nook_dowsing_rod.answer");
    /** A belt, of rope or of chain, put round two Drive Wheels, and one taken off or snapped. */
    public static final Supplier<SoundEvent> DRIVE_BELT_FIT_ROPE = event("block.drive_belt.fit_rope");
    public static final Supplier<SoundEvent> DRIVE_BELT_FIT_CHAIN = event("block.drive_belt.fit_chain");
    public static final Supplier<SoundEvent> DRIVE_BELT_SNAP_ROPE = event("block.drive_belt.snap_rope");
    public static final Supplier<SoundEvent> DRIVE_BELT_SNAP_CHAIN = event("block.drive_belt.snap_chain");
    /** Taken a floor up or down by an Elevator. */
    public static final Supplier<SoundEvent> ELEVATOR_RIDE = event("block.elevator.ride");
    /** One of our Cushions laid down. */
    public static final Supplier<SoundEvent> CUSHION_PLACE = event("entity.cushion.place");
    /** An If mirror's last throw fallen, its world set; and someone through it, heard on both sides. */
    public static final Supplier<SoundEvent> IF_MIRROR_SET = event("block.if_mirror.set");
    public static final Supplier<SoundEvent> IF_MIRROR_PASS = event("block.if_mirror.pass");
    /** Velarium armour put on: a holder, as an armour's material wants it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARMOR_EQUIP_VELARIUM = SOUND_EVENTS.register("item.armor.equip_velarium",
            () -> SoundEvent.createVariableRangeEvent(Nookworks.id("item.armor.equip_velarium")));
    /** A dispenser's Fine Shears cutting the comb out of a beehive. */
    public static final Supplier<SoundEvent> WOOL_SHEARS_COMB = event("item.wool_shears.comb");
    /** Benches, desks or wall shelves joined or parted with a Wrench. */
    public static final Supplier<SoundEvent> WRENCH_JOIN = event("item.wrench.join");
    /** A Label stuck on, and one come off. */
    public static final Supplier<SoundEvent> LABEL_STICK = event("entity.label.stick");
    public static final Supplier<SoundEvent> LABEL_PEEL = event("entity.label.peel");
    /** A Laser's beam through a tree or a fruit's stem. */
    public static final Supplier<SoundEvent> LASER_CUT = event("block.laser.cut");
    /** Liquid experience bottled at an enchanting table. */
    public static final Supplier<SoundEvent> ENCHANTING_TABLE_BOTTLE = event("block.enchanting_table.bottle");
    /** A Spawn Egg Brewer done with an egg. */
    public static final Supplier<SoundEvent> SPAWN_EGG_BREWER_DONE = event("block.spawn_egg_brewer.done");
    /** A Lode Pearl thrown, and its thrower set down by the lodestone, heard at both ends of the trip. */
    public static final Supplier<SoundEvent> LODE_PEARL_THROW = event("item.lode_pearl.throw");
    public static final Supplier<SoundEvent> LODE_PEARL_ARRIVE = event("item.lode_pearl.arrive");
    /** A Lode Pearl bound to a lodestone, or a lodestone named. */
    public static final Supplier<SoundEvent> LODESTONE_BIND = event("block.lodestone.bind");
    /** Rope untied, cut with shears, and come down as its post goes. */
    public static final Supplier<SoundEvent> ROPE_UNTIE = event("entity.rope.untie");
    public static final Supplier<SoundEvent> ROPE_CUT = event("entity.rope.cut");
    public static final Supplier<SoundEvent> ROPE_BREAK = event("entity.rope.break");
    /** A Filament Bulb switched on or off. */
    public static final Supplier<SoundEvent> FILAMENT_BULB_ON = event("block.filament_bulb.on");
    public static final Supplier<SoundEvent> FILAMENT_BULB_OFF = event("block.filament_bulb.off");
    /** Berries, or a lantern, hung on a Hook and taken off it. */
    public static final Supplier<SoundEvent> HOOK_HANG_PLANT = event("block.hook.hang_plant");
    public static final Supplier<SoundEvent> HOOK_PICK_PLANT = event("block.hook.pick_plant");
    public static final Supplier<SoundEvent> HOOK_HANG_LANTERN = event("block.hook.hang_lantern");
    public static final Supplier<SoundEvent> HOOK_TAKE_LANTERN = event("block.hook.take_lantern");
    /** A Spawner Link paired with its sender. */
    public static final Supplier<SoundEvent> SPAWNER_LINK_BIND = event("block.spawner_link.bind");
    /** A Trading Counter's trade made. */
    public static final Supplier<SoundEvent> TRADING_COUNTER_SOLD = event("block.trading_counter.sold");
    /** A Dock-a-Daemon Door open onto the Nether, now and then, and someone through any of them, heard on both sides. */
    public static final Supplier<SoundEvent> DAEMON_DOOR_PORTAL = event("block.daemon_door.portal");
    public static final Supplier<SoundEvent> DAEMON_DOOR_TRAVEL = event("block.daemon_door.travel");

    /** The Dock-a-Daemon Door's leaf along its rail: made here, not at their registering, as its kind of door is made before that. */
    public static final SoundEvent DAEMON_DOOR_OPEN = SoundEvent.createVariableRangeEvent(Nookworks.id("block.daemon_door.open"));
    public static final SoundEvent DAEMON_DOOR_CLOSE = SoundEvent.createVariableRangeEvent(Nookworks.id("block.daemon_door.close"));

    static {
        SOUND_EVENTS.register("block.daemon_door.open", () -> DAEMON_DOOR_OPEN);
        SOUND_EVENTS.register("block.daemon_door.close", () -> DAEMON_DOOR_CLOSE);
    }

    private ModSounds() {}

    private static Supplier<SoundEvent> event(String name) {
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(Nookworks.id(name)));
    }
}
