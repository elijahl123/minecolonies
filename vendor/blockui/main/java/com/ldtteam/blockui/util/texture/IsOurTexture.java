package com.ldtteam.blockui.util.texture;

import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps track of texture providers BlockUI registered. Vanilla loads textures lazily through providers and has no way to ask for the
 * registered one.
 */
public final class IsOurTexture
{
    private static final Map<TextureManager, Map<Identifier, TextureProvider<?, ?>>> REGISTERED = new WeakHashMap<>();

    private IsOurTexture()
    {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Mostly to deny loops in loading (since we load during rendering)
     *
     * @return true if given texture is from BlockUI
     */
    public static boolean isOur(final TextureManager textureManager, final Identifier resLoc)
    {
        return getProvider(textureManager, resLoc) != null;
    }

    /**
     * @return provider registered by BlockUI, or null
     */
    static synchronized TextureProvider<?, ?> getProvider(final TextureManager textureManager, final Identifier resLoc)
    {
        final Map<Identifier, TextureProvider<?, ?>> providers = REGISTERED.get(textureManager);
        return providers == null ? null : providers.get(resLoc);
    }

    /**
     * Registers the provider, unless it is registered already.
     */
    static synchronized void register(final TextureManager textureManager, final Identifier resLoc, final TextureProvider<?, ?> provider)
    {
        if (REGISTERED.computeIfAbsent(textureManager, key -> new ConcurrentHashMap<>()).put(resLoc, provider) != provider)
        {
            textureManager.registerProvider(resLoc, provider);
        }
    }
}
