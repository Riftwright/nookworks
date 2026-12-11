package dev.nookworks.furniture;

import dev.nookworks.registry.ModRugs;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * Vanilla's cushion in one of the colours vanilla lacks ({@link ModRugs#SHADES}; prototype, 2026-12-11): sat on, placed and
 * broken as vanilla's, drawn as its white cushion tinted ({@code client.render.NewCushionRenderer}), and giving back its
 * own item. Its vanilla colour is the dye nearest it, for the crumbs it leaves when broken.
 */
public class NewCushion extends Cushion {
    private static final EntityDataAccessor<Integer> DATA_SHADE = SynchedEntityData.defineId(NewCushion.class, EntityDataSerializers.INT);

    @SuppressWarnings("unchecked")
    public NewCushion(EntityType<? extends Cushion> type, Level level) {
        super((EntityType<Cushion>) type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SHADE, 0);
    }

    public int shade() {
        int i = this.entityData.get(DATA_SHADE);
        return i >= 0 && i < ModRugs.SHADES.size() ? i : 0;
    }

    public void setShade(int shade) {
        this.entityData.set(DATA_SHADE, shade);
        setColor(ModRugs.SHADES.get(shade()).nearest());
    }

    private ItemStack item() {
        ItemStack stack = new ItemStack(ModRugs.CUSHION_ITEMS.get(shade()).get());
        stack.set(DataComponents.CUSTOM_NAME, getCustomName());
        return stack;
    }

    @Override
    public void dropItem(ServerLevel level, @Nullable Entity causedBy) {
        playSound(SoundEvents.CUSHION_BREAK, 1.0F, 1.0F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.WOOL.pick(getColor()).defaultBlockState()),
                getX(), getY(2.0 / 3.0), getZ(), 10, getBbWidth() / 4.0F, getBbHeight() / 4.0F, getBbWidth() / 4.0F, 0.05);
        if (level.getGameRules().get(GameRules.ENTITY_DROPS) && !(causedBy instanceof Player player && player.hasInfiniteMaterials())) {
            ItemEntity dropped = spawnAtLocation(level, item());
            if (dropped != null && causedBy instanceof LightningBolt) {
                dropped.setInvulnerableTime(20);
            }
        }
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(ModRugs.CUSHION_ITEMS.get(shade()).get());
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putString("new_color", ModRugs.SHADES.get(shade()).name());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        String name = input.getStringOr("new_color", "");
        for (int i = 0; i < ModRugs.SHADES.size(); i++) {
            if (ModRugs.SHADES.get(i).name().equals(name)) {
                setShade(i);
            }
        }
    }
}
