package com.ldtteam.shim.client;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Registers renderers and screens. Since 26.4 they live in client registries, under the id of the type they belong to.
 */
public final class ClientRegistryCompat
{
    private ClientRegistryCompat()
    {
        throw new IllegalStateException("Utility class");
    }

    public static <T extends Entity> void registerEntityRenderer(final EntityType<? extends T> type, final EntityRendererProvider<T> provider)
    {
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(type), provider);
    }

    public static <T extends BlockEntity, S extends BlockEntityRenderState> void registerBlockEntityRenderer(
        final BlockEntityType<? extends T> type,
        final BlockEntityRendererProvider<T, S> provider)
    {
        Registry.register(BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), provider);
    }

    public static void registerMenuScreen(final MenuType<?> type, final MenuScreens.ScreenConstructor<?, ?> constructor)
    {
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(type), constructor);
    }
}
