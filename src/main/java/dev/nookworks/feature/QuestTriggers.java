package dev.nookworks.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.nookworks.Nookworks;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.ItemPredicate;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jspecify.annotations.Nullable;

/**
 * Advancement triggers of our own, for what the pack's quests ask of the machines and no vanilla trigger tells (DECISIONS,
 * "What the quest book counts"). Each goes to the machine's owner ({@link OwnerCredits}: kept for them while they are
 * away, and given at their next login). Every condition is optional; one left out matches anything.
 * <ul>
 * <li>{@code nookworks:machine_job} - a machine of ours finished a job ({@link dev.nookworks.machine.MachineJobs}):
 * {@code block} (a block, a list or a {@code #tag}: which machine), {@code recipe} (the recipe's id, for a machine that
 * works by recipes), {@code input} (an item predicate: anything the job used up matches it), {@code made} (an item
 * predicate: anything the job made matches it - with {@code {}}, the job made something).</li>
 * <li>{@code nookworks:belt_turn} - a Motor turned machines through a belt: {@code machines}, the fewest it turned at
 * once.</li>
 * <li>{@code nookworks:power_network} - every few seconds, for the owner of each Generator and Diesel Generator, its cable
 * network as it is: {@code running}, the fewest machines of ours working on it at once; {@code kinds}, the fewest kinds
 * of them working; {@code generators}, the generators that may be on it (every one there must be of these - only Diesel
 * Generators, say); {@code generator_count}, how many generators are on it (bounds, as vanilla's: {@code 1} or
 * {@code {"min": 2}}).</li>
 * </ul>
 * PORT: a condition's {@code player} is 1.21.1's entity predicate (26.3: a loot condition), as every vanilla trigger's here.
 */
public final class QuestTriggers {
    public static final DeferredRegister<CriterionTrigger<?>> TRIGGERS = DeferredRegister.create(Registries.TRIGGER_TYPE, Nookworks.MODID);

    public static final DeferredHolder<CriterionTrigger<?>, MachineJobTrigger> MACHINE_JOB = TRIGGERS.register("machine_job", MachineJobTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, BeltTurnTrigger> BELT_TURN = TRIGGERS.register("belt_turn", BeltTurnTrigger::new);
    public static final DeferredHolder<CriterionTrigger<?>, PowerNetworkTrigger> POWER_NETWORK = TRIGGERS.register("power_network",
            PowerNetworkTrigger::new);

    private QuestTriggers() {}

    /**
     * One job a machine finished, as kept for its owner: the machine's block, the recipe it followed (if it works by
     * recipes), and copies of what it used up and what it made.
     */
    public record Job(ResourceLocation block, Optional<ResourceLocation> recipe, List<ItemStack> consumed, List<ItemStack> made) {
        public static final Codec<Job> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("block").forGetter(Job::block),
                ResourceLocation.CODEC.optionalFieldOf("recipe").forGetter(Job::recipe),
                ItemStack.CODEC.listOf().optionalFieldOf("consumed", List.of()).forGetter(Job::consumed),
                ItemStack.CODEC.listOf().optionalFieldOf("made", List.of()).forGetter(Job::made)).apply(i, Job::new));

        public static Job of(Block block, @Nullable ResourceLocation recipe, List<ItemStack> consumed, List<ItemStack> made) {
            return new Job(BuiltInRegistries.BLOCK.getKey(block), Optional.ofNullable(recipe), copies(consumed), copies(made));
        }

        private static List<ItemStack> copies(List<ItemStack> stacks) {
            List<ItemStack> out = new ArrayList<>(stacks.size());
            for (ItemStack stack : stacks) {
                if (!stack.isEmpty()) {
                    out.add(stack.copy());
                }
            }
            return List.copyOf(out);
        }

        /**
         * Whether it is the same job as {@code other} but for what came out: the same machine, the same recipe and the same
         * things used up (how many of each not asked). What came out is not asked: a Sifter's finds differ from one block
         * of gravel to the next, and each list of them was a job of its own ({@link #withMade}).
         */
        public boolean sameAs(Job other) {
            return this.block.equals(other.block) && this.recipe.equals(other.recipe) && sameItems(this.consumed, other.consumed);
        }

        /**
         * This job with what {@code other} made beside its own: each kind of thing either made, once, the most of it that
         * came out of one job. A condition on {@code made} holds if any one of them matches, so it holds of this as it held
         * of one of the two - for two jobs that are the {@link #sameAs same}. This job itself when {@code other} adds nothing.
         */
        public Job withMade(Job other) {
            List<ItemStack> all = new ArrayList<>(this.made);
            boolean more = false;
            for (ItemStack stack : other.made) {
                boolean known = false;
                for (int i = 0; i < all.size() && !known; i++) {
                    if (ItemStack.isSameItemSameComponents(all.get(i), stack)) {
                        known = true;
                        if (stack.getCount() > all.get(i).getCount()) {
                            all.set(i, stack.copy());
                            more = true;
                        }
                    }
                }
                if (!known) {
                    all.add(stack.copy());
                    more = true;
                }
            }
            return more ? new Job(this.block, this.recipe, this.consumed, List.copyOf(all)) : this;
        }

        private static boolean sameItems(List<ItemStack> a, List<ItemStack> b) {
            if (a.size() != b.size()) {
                return false;
            }
            for (int i = 0; i < a.size(); i++) {
                if (!ItemStack.isSameItemSameComponents(a.get(i), b.get(i))) {
                    return false;
                }
            }
            return true;
        }

        public Block blockValue() {
            return BuiltInRegistries.BLOCK.get(this.block);
        }
    }

    /** A machine of ours finished a job: see the class's note. */
    public static final class MachineJobTrigger extends SimpleCriterionTrigger<MachineJobTrigger.Instance> {
        @Override
        public Codec<Instance> codec() {
            return Instance.CODEC;
        }

        public void trigger(ServerPlayer player, Job job) {
            Block block = job.blockValue();
            this.trigger(player, instance -> instance.matches(block, job));
        }

        public record Instance(Optional<ContextAwarePredicate> player, Optional<HolderSet<Block>> block, Optional<ResourceLocation> recipe,
                Optional<ItemPredicate> input, Optional<ItemPredicate> made) implements SimpleCriterionTrigger.SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    RegistryCodecs.homogeneousList(Registries.BLOCK).optionalFieldOf("block").forGetter(Instance::block),
                    ResourceLocation.CODEC.optionalFieldOf("recipe").forGetter(Instance::recipe),
                    ItemPredicate.CODEC.optionalFieldOf("input").forGetter(Instance::input),
                    ItemPredicate.CODEC.optionalFieldOf("made").forGetter(Instance::made)).apply(i, Instance::new));

            public boolean matches(Block machine, Job job) {
                return (this.block.isEmpty() || this.block.get().contains(machine.builtInRegistryHolder()))
                        && (this.recipe.isEmpty() || job.recipe().equals(this.recipe))
                        && (this.input.isEmpty() || job.consumed().stream().anyMatch(this.input.get()))
                        && (this.made.isEmpty() || job.made().stream().anyMatch(this.made.get()));
            }
        }
    }

    /** A Motor turned machines through a belt: see the class's note. */
    public static final class BeltTurnTrigger extends SimpleCriterionTrigger<BeltTurnTrigger.Instance> {
        @Override
        public Codec<Instance> codec() {
            return Instance.CODEC;
        }

        public void trigger(ServerPlayer player, int machines) {
            this.trigger(player, instance -> machines >= instance.machines());
        }

        public record Instance(Optional<ContextAwarePredicate> player, int machines) implements SimpleCriterionTrigger.SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("machines", 1).forGetter(Instance::machines)).apply(i, Instance::new));
        }
    }

    /**
     * A cable network as a generator's owner is told of it: how many machines of ours work on it now, of how many kinds,
     * and the generators on it (each kind once) and how many there are.
     */
    public record Network(int running, int kinds, Set<ResourceLocation> generators, int generatorCount) {
        public static final Codec<Network> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("running").forGetter(Network::running),
                Codec.INT.fieldOf("kinds").forGetter(Network::kinds),
                ResourceLocation.CODEC.listOf().<Set<ResourceLocation>>xmap(Set::copyOf, List::copyOf).fieldOf("generators").forGetter(Network::generators),
                Codec.INT.fieldOf("generator_count").forGetter(Network::generatorCount)).apply(i, Network::new));

        /** Whether this tells all {@code other} does: the same generators, and as many machines running, of as many kinds. */
        public boolean covers(Network other) {
            return this.generators.equals(other.generators) && this.generatorCount == other.generatorCount
                    && this.running >= other.running && this.kinds >= other.kinds;
        }
    }

    /** A generator's network, every few seconds: see the class's note. */
    public static final class PowerNetworkTrigger extends SimpleCriterionTrigger<PowerNetworkTrigger.Instance> {
        @Override
        public Codec<Instance> codec() {
            return Instance.CODEC;
        }

        public void trigger(ServerPlayer player, Network network) {
            this.trigger(player, instance -> instance.matches(network));
        }

        public record Instance(Optional<ContextAwarePredicate> player, int running, int kinds, Optional<HolderSet<Block>> generators,
                MinMaxBounds.Ints generatorCount) implements SimpleCriterionTrigger.SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(i -> i.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player),
                    Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("running", 0).forGetter(Instance::running),
                    Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("kinds", 0).forGetter(Instance::kinds),
                    RegistryCodecs.homogeneousList(Registries.BLOCK).optionalFieldOf("generators").forGetter(Instance::generators),
                    MinMaxBounds.Ints.CODEC.optionalFieldOf("generator_count", MinMaxBounds.Ints.ANY).forGetter(Instance::generatorCount))
                    .apply(i, Instance::new));

            public boolean matches(Network network) {
                if (network.running() < this.running || network.kinds() < this.kinds || !this.generatorCount.matches(network.generatorCount())) {
                    return false;
                }
                if (this.generators.isPresent()) {
                    for (ResourceLocation id : network.generators()) {
                        if (!this.generators.get().contains(BuiltInRegistries.BLOCK.get(id).builtInRegistryHolder())) {
                            return false;
                        }
                    }
                }
                return true;
            }
        }
    }
}
