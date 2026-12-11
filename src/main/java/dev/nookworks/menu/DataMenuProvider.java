package dev.nookworks.menu;

import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuConstructor;

/**
 * A screen's menu that sends the client what it needs to make its side of the screen (read by the menu type's factory,
 * {@code IMenuTypeExtension.create}). NeoForge 26.4's betas took away {@code Player.openMenu(provider, data)}
 * (26.4.0.2-beta): the data goes with the provider instead, as NeoForge 26.3 already allows, so both lines open their
 * screens the same way - {@code player.openMenu(new DataMenuProvider(...))}. (26.3's SimpleMenuProvider is final, so
 * this is one of its own.)
 */
public final class DataMenuProvider implements MenuProvider {
    private final MenuConstructor menu;
    private final Component title;
    private final Consumer<RegistryFriendlyByteBuf> data;

    public DataMenuProvider(MenuConstructor menu, Component title, Consumer<RegistryFriendlyByteBuf> data) {
        this.menu = menu;
        this.title = title;
        this.data = data;
    }

    @Override
    public Component getDisplayName() {
        return this.title;
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return this.menu.createMenu(containerId, inventory, player);
    }

    @Override
    public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buffer) {
        this.data.accept(buffer);
    }
}
