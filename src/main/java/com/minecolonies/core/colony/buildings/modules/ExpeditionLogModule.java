package com.minecolonies.core.colony.buildings.modules;

import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import com.minecolonies.api.colony.buildings.modules.IPersistentModule;
import com.minecolonies.core.colony.buildings.modules.expedition.ExpeditionLog;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Building module that stores an expedition log
 */
public class ExpeditionLogModule extends AbstractBuildingModule implements IPersistentModule
{
    private static final String TAG_LOG = "expedition";

    @NotNull private ExpeditionLog log = new ExpeditionLog();
    @Nullable private final Identifier research;

    public ExpeditionLogModule(@Nullable Identifier research)
    {
        this.research = research;
    }

    /**
     * Show the log of another expedition from now on. Two workers can be away at the same time, the hut shows the one who left last.
     *
     * @param log the log of the new expedition.
     */
    public void setLog(@NotNull final ExpeditionLog log)
    {
        this.log = log;
        markDirty();
    }

    @NotNull
    public ExpeditionLog getLog()
    {
        return this.log;
    }

    @Override
    public void serializeNBT(@NotNull final HolderLookup.Provider provider, @NotNull final CompoundTag compound)
    {
        this.log.serializeNBT(provider, compound);
    }

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, @NotNull final CompoundTag compound)
    {
        final CompoundTag log = compound.contains(TAG_LOG) ? compound.getCompoundOrEmpty(TAG_LOG) : compound;
        this.log.deserializeNBT(provider, log);
    }

    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf)
    {
        final boolean unlocked = research == null || getBuilding().getColony().getResearchManager().getResearchEffects().getEffectStrength(research) > 0;

        buf.writeBoolean(unlocked);
        if (unlocked)
        {
            this.log.serialize(buf);
        }
    }

}
