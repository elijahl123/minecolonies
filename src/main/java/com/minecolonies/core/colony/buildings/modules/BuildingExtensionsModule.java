package com.minecolonies.core.colony.buildings.modules;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildingextensions.IBuildingExtension;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import com.minecolonies.api.colony.buildings.modules.IBuildingModule;
import com.minecolonies.api.colony.buildings.modules.IPersistentModule;
import com.minecolonies.api.colony.buildings.modules.ITickingModule;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static com.minecolonies.api.util.constant.NbtTagConstants.*;

/**
 * Abstract class to list all building extensions (assigned) to a building.
 */
public abstract class BuildingExtensionsModule extends AbstractBuildingModule implements IPersistentModule, IBuildingModule, ITickingModule
{
    /**
     * NBT tag to store assign manually.
     */
    private static final String TAG_ASSIGN_MANUALLY = "assign";
    private static final String TAG_CURRENT_EXTENSION = "currex";
    private static final String TAG_CURRENT_EXTENSIONS = "currexs";
    private static final String TAG_CITIZEN = "citizen";

    /**
     * A map of building extensions, along with their unix timestamp of when they can next be checked again.
     */
    private final Map<IBuildingExtension.ExtensionId, Integer> checkedExtensions = new Object2IntOpenHashMap<>();

    /**
     * The building extension each worker of the hut is currently working on, by citizen id.
     */
    private final Map<Integer, IBuildingExtension.ExtensionId> currentExtensions = new HashMap<>();

    /**
     * The current building extension of a save from before a hut could have several workers. The first worker who asks continues there.
     */
    @Nullable
    private IBuildingExtension.ExtensionId unclaimedExtensionId;

    /**
     * Building extensions should be assigned manually to the citizen.
     */
    private boolean shouldAssignManually = false;

    @Override
    public void onColonyTick(@NotNull final IColony colony)
    {
        claimExtensions();
    }

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        shouldAssignManually = compound.getBooleanOr(TAG_ASSIGN_MANUALLY, false);
        final ListTag listTag = compound.getListOrEmpty(TAG_BUILDING_EXTENSIONS);
        for (int i = 0; i < listTag.size(); ++i)
        {
            final CompoundTag tag = listTag.getCompoundOrEmpty(i);
            checkedExtensions.put(IBuildingExtension.ExtensionId.deserializeNBT(provider, tag.getCompoundOrEmpty(TAG_ID)), compound.getIntOr(TAG_DAY, 0));
        }
        if (compound.contains(TAG_CURRENT_EXTENSION))
        {
            unclaimedExtensionId = IBuildingExtension.ExtensionId.deserializeNBT(provider, compound.getCompoundOrEmpty(TAG_CURRENT_EXTENSION));
        }
        currentExtensions.clear();
        final ListTag currentTag = compound.getListOrEmpty(TAG_CURRENT_EXTENSIONS);
        for (int i = 0; i < currentTag.size(); ++i)
        {
            final CompoundTag tag = currentTag.getCompoundOrEmpty(i);
            currentExtensions.put(tag.getIntOr(TAG_CITIZEN, 0), IBuildingExtension.ExtensionId.deserializeNBT(provider, tag.getCompoundOrEmpty(TAG_CURRENT_EXTENSION)));
        }
    }

    @Override
    public void serializeNBT(@NotNull final HolderLookup.Provider provider, CompoundTag compound)
    {
        compound.putBoolean(TAG_ASSIGN_MANUALLY, shouldAssignManually);

        final ListTag listTag = new ListTag();
        for (final Map.Entry<IBuildingExtension.ExtensionId, Integer> entry : checkedExtensions.entrySet())
        {
            final CompoundTag listEntry = new CompoundTag();
            compound.put(TAG_ID, entry.getKey().serializeNBT(provider));
            listEntry.putLong(TAG_DAY, entry.getValue());
            listTag.add(listEntry);
        }
        compound.put(TAG_LIST, listTag);
        if (unclaimedExtensionId != null)
        {
            compound.put(TAG_CURRENT_EXTENSION, unclaimedExtensionId.serializeNBT(provider));
        }
        final ListTag currentTag = new ListTag();
        for (final Map.Entry<Integer, IBuildingExtension.ExtensionId> entry : currentExtensions.entrySet())
        {
            final CompoundTag tag = new CompoundTag();
            tag.putInt(TAG_CITIZEN, entry.getKey());
            tag.put(TAG_CURRENT_EXTENSION, entry.getValue().serializeNBT(provider));
            currentTag.add(tag);
        }
        compound.put(TAG_CURRENT_EXTENSIONS, currentTag);
    }

    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf)
    {
        buf.writeBoolean(shouldAssignManually);
        buf.writeInt(getMaxExtensionCount());
    }

    /**
     * Getter to obtain the maximum building extension count.
     *
     * @return an integer stating the maximum building extension count.
     */
    protected abstract int getMaxExtensionCount();

    /**
     * Get the class type which is expected for the building extensions to have.
     *
     * @return the class type.
     */
    public abstract Class<?> getExpectedExtensionType();

    /**
     * Getter of the building extension a worker is currently working on.
     *
     * @param worker the worker.
     * @return a building extension object.
     */
    @Nullable
    public IBuildingExtension getCurrentExtension(@NotNull final ICitizenData worker)
    {
        if (unclaimedExtensionId != null)
        {
            currentExtensions.putIfAbsent(worker.getId(), unclaimedExtensionId);
            unclaimedExtensionId = null;
        }

        final IBuildingExtension.ExtensionId current = currentExtensions.get(worker.getId());
        return current == null ? null : building.getColony().getServerBuildingManager().getMatchingBuildingExtension(current);
    }

    /**
     * Check whether another worker of this hut is working on a building extension.
     *
     * @param extension the building extension.
     * @param worker    the worker who asks.
     * @return true if somebody else is on it.
     */
    private boolean isUsedByOther(@NotNull final IBuildingExtension.ExtensionId extension, @NotNull final ICitizenData worker)
    {
        for (final Map.Entry<Integer, IBuildingExtension.ExtensionId> entry : currentExtensions.entrySet())
        {
            if (entry.getKey() != worker.getId() && extension.equals(entry.getValue()))
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Retrieves the building extension to work on for the citizen, as long as the current building extension has work, it will keep returning that building extension.
     * Else it will retrieve a random building extension to work on for the citizen.
     * This method will also automatically claim any building extensions that are not in use if the building is on automatic assignment mode.
     * Two workers of one hut never get the same building extension.
     *
     * @param worker the worker.
     * @return a building extension to work on.
     */
    @Nullable
    public IBuildingExtension getBuildingExtensionToWorkOn(@NotNull final ICitizenData worker)
    {
        final IBuildingExtension currentExtension = getCurrentExtension(worker);
        if (currentExtension != null)
        {
            return currentExtension;
        }

        // Somebody who left the hut gives their building extension back.
        currentExtensions.keySet().removeIf(id -> building.getAllAssignedCitizen().stream().noneMatch(citizen -> citizen.getId() == id));

        IBuildingExtension.ExtensionId lastUsedExtension = null;
        int lastUsedExtensionDay = building.getColony().getDay();

        for (final IBuildingExtension extension : getOwnedExtensions())
        {
            if (isUsedByOther(extension.getId(), worker))
            {
                continue;
            }

            if (!checkedExtensions.containsKey(extension.getId()))
            {
                currentExtensions.put(worker.getId(), extension.getId());
                return extension;
            }

            final int lastDay = checkedExtensions.get(extension.getId());
            if (lastDay < lastUsedExtensionDay)
            {
                lastUsedExtension = extension.getId();
                lastUsedExtensionDay = lastDay;
            }
        }
        if (lastUsedExtension == null)
        {
            currentExtensions.remove(worker.getId());
            return null;
        }
        currentExtensions.put(worker.getId(), lastUsedExtension);
        return getCurrentExtension(worker);
    }

    /**
     * Returns list of owned building extensions.
     *
     * @return a list of building extension objects.
     */
    @NotNull
    public final List<IBuildingExtension> getOwnedExtensions()
    {
        return getMatchingExtension(f -> building.getID().equals(f.getBuildingId()));
    }

    /**
     * Returns list of building extensions.
     *
     * @return a list of building extension objects.
     */
    @NotNull
    public abstract List<IBuildingExtension> getMatchingExtension(final Predicate<IBuildingExtension>  predicateToMatch);

    /**
     * Attempt to automatically claim free building extensions, if possible and if any building extensions are available.
     */
    public void claimExtensions()
    {
        if (!shouldAssignManually)
        {
            for (final IBuildingExtension extension : getFreeExtensions())
            {
                if (assignExtension(extension))
                {
                    break;
                }
            }
        }
    }

    /**
     * Returns list of free building extensions.
     *
     * @return a list of building extension objects.
     */
    public final List<IBuildingExtension> getFreeExtensions()
    {
        return getMatchingExtension(extension -> !extension.isTaken());
    }

    /**
     * Method called to assign a building extension to the building.
     *
     * @param extension the building extension to add.
     */
    public boolean assignExtension(final IBuildingExtension extension)
    {
        if (canAssignExtension(extension))
        {
            extension.setBuilding(building.getID());
            markDirty();
            return true;
        }
        return false;
    }

    /**
     * Check to see if a new building extension can be assigned to the worker.
     *
     * @param extension the building extension which is being added.
     * @return true if so.
     */
    public final boolean canAssignExtension(final IBuildingExtension extension)
    {
        return getOwnedExtensions().size() < getMaxExtensionCount() && canAssignExtensionOverride(extension);
    }

    @Override
    public void markDirty()
    {
        super.markDirty();
        building.getColony().getServerBuildingManager().markBuildingExtensionsDirty();
    }

    /**
     * Additional checks to see if this building extension can be assigned to the building.
     *
     * @param extension the building extension which is being added.
     * @return true if so.
     */
    protected abstract boolean canAssignExtensionOverride(final IBuildingExtension extension);

    /**
     * Getter for the assign manually.
     *
     * @return true if he should.
     */
    public final boolean assignManually()
    {
        return shouldAssignManually;
    }

    /**
     * Checks if the building has any building extensions.
     *
     * @return true if he has none.
     */
    public final boolean hasNoExtensions()
    {
        return getOwnedExtensions().isEmpty();
    }

    /**
     * Switches the assign manually of the building.
     *
     * @param assignManually true if assignment should be manual.
     */
    public final void setAssignManually(final boolean assignManually)
    {
        this.shouldAssignManually = assignManually;
    }

    /**
     * Method called to free a building extension.
     *
     * @param extension the building extension to be freed.
     */
    public void freeExtension(final IBuildingExtension extension)
    {
        extension.resetOwningBuilding();
        markDirty();

        if (extension.getId().equals(unclaimedExtensionId))
        {
            unclaimedExtensionId = null;
        }
        if (currentExtensions.values().removeIf(extension.getId()::equals))
        {
            checkedExtensions.put(extension.getId(), building.getColony().getDay());
        }
    }

    /**
     * Resets the current building extension of a worker if they indicate this building extension should no longer be worked on.
     *
     * @param worker the worker.
     */
    public void resetCurrentExtension(@NotNull final ICitizenData worker)
    {
        final IBuildingExtension.ExtensionId current = currentExtensions.remove(worker.getId());
        if (current != null)
        {
            checkedExtensions.put(current, building.getColony().getDay());
        }
    }
}
