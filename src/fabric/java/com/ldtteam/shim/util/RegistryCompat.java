package com.ldtteam.shim.util;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;

/**
 * Since 26.4 buffers and value inputs expose their registries only as {@link HolderGetter.Provider}. The game always backs them with the
 * full registry access (or a lookup made from it), which the mod's NBT code needs, so these methods hand that back.
 */
public final class RegistryCompat
{
    private RegistryCompat()
    {
    }

    /**
     * @return the registry access behind the buffer.
     */
    public static RegistryAccess access(final RegistryFriendlyByteBuf buf)
    {
        if (buf.registries() instanceof final RegistryAccess access)
        {
            return access;
        }
        throw new IllegalStateException("Buffer is not backed by a RegistryAccess: " + buf.registries().getClass().getName());
    }

    /**
     * @return the holder lookup behind a holder getter provider, e.g. {@code ValueInput#lookup()}.
     */
    public static HolderLookup.Provider lookup(final HolderGetter.Provider provider)
    {
        if (provider instanceof final HolderLookup.Provider lookup)
        {
            return lookup;
        }
        throw new IllegalStateException("Registries don't support lookups: " + provider.getClass().getName());
    }
}
