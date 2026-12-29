package com.minecolonies.core.colony.buildings.workerbuildings;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.ListTag;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.core.colony.buildings.modules.GraveyardManagementModule;
import com.minecolonies.core.tileentities.TileEntityGrave;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.WorldUtil;
import com.minecolonies.core.colony.buildings.AbstractBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static com.minecolonies.api.util.constant.EquipmentLevelConstants.TOOL_LEVEL_WOOD_OR_GOLD;

/**
 * Class which handles the graveyard building.
 */
public class BuildingGraveyard extends AbstractBuilding
{
    /**
     * Descriptive string of the building.
     */
    private static final String GRAVEYARD = "graveyard";

    /**
     * The maximum building level of the hut.
     */
    private static final int MAX_BUILDING_LEVEL = 5;

    /**
     * The last field tag.
     */
    private static final String TAG_CURRENT_GRAVE = "currentGRAVE";
    private static final String TAG_CURRENT_GRAVES = "currentgraves";
    private static final String TAG_UNDERTAKER = "undertaker";

    /**
     * The grave the undertaker is currently collecting.
     */
    private final Map<Integer, BlockPos> currentGraves = new HashMap<>();

    /**
     * Public constructor which instantiates the building.
     *
     * @param c the colony the building is in.
     * @param l the position it has been placed (it's id).
     */
    public BuildingGraveyard(final IColony c, final BlockPos l)
    {
        super(c, l);
        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.shovel.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new com.minecolonies.api.util.Tuple<>(1, true));
        keepX.put(itemStack -> itemStack.getItem() == Items.TOTEM_OF_UNDYING, new com.minecolonies.api.util.Tuple<>(2, true));
    }

    /**
     * Clear the current grave the undertaker is currently working on.
     */
    public void clearCurrentGrave(@NotNull final ICitizenData undertaker)
    {
        currentGraves.remove(undertaker.getId());
    }

    /**
     * Give up the current grave of an undertaker, so that a colleague can take care of it.
     *
     * @param undertaker the undertaker.
     */
    public void releaseGrave(@NotNull final ICitizenData undertaker)
    {
        final BlockPos grave = currentGraves.remove(undertaker.getId());
        if (grave != null)
        {
            colony.getGraveManager().unReserveGrave(grave);
        }
    }

    /**
     * Retrieves a random grave to work on for the undertaker.
     *
     * @return a field to work on.
     */
    @Nullable
    public BlockPos getGraveToWorkOn(@NotNull final ICitizenData undertaker)
    {
        final BlockPos currentGrave = currentGraves.remove(getGraveOwner(undertaker));
        if (currentGrave != null)
        {
            if (WorldUtil.isBlockLoaded(colony.getWorld(), currentGrave))
            {
                final BlockEntity tileEntity = getColony().getWorld().getBlockEntity(currentGrave);
                if (tileEntity instanceof TileEntityGrave)
                {
                    currentGraves.put(undertaker.getId(), currentGrave);
                    return currentGrave;
                }
            }

            colony.getGraveManager().unReserveGrave(currentGrave);
        }

        final BlockPos nextGrave = colony.getGraveManager().reserveNextFreeGrave();
        if (nextGrave != null)
        {
            currentGraves.put(undertaker.getId(), nextGrave);
        }
        return nextGrave;
    }

    /**
     * Find out whose grave an undertaker works on: their own one, or the one somebody left behind who isn't an undertaker here anymore.
     *
     * @param undertaker the undertaker.
     * @return the citizen id the grave is stored for.
     */
    private int getGraveOwner(@NotNull final ICitizenData undertaker)
    {
        if (!currentGraves.containsKey(undertaker.getId()))
        {
            for (final int owner : currentGraves.keySet())
            {
                if (getAllAssignedCitizen().stream().noneMatch(citizen -> citizen.getId() == owner))
                {
                    return owner;
                }
            }
        }
        return undertaker.getId();
    }

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        super.deserializeNBT(provider, compound);

        if (compound.contains(TAG_CURRENT_GRAVE))
        {
            // A save from before a graveyard could have several undertakers, 0 is no citizen's id.
            currentGraves.put(0, BlockPosUtil.read(compound, TAG_CURRENT_GRAVE));
        }
        final ListTag gravesTag = compound.getListOrEmpty(TAG_CURRENT_GRAVES);
        for (int i = 0; i < gravesTag.size(); i++)
        {
            final CompoundTag tag = gravesTag.getCompoundOrEmpty(i);
            currentGraves.put(tag.getIntOr(TAG_UNDERTAKER, 0), BlockPosUtil.read(tag, TAG_CURRENT_GRAVE));
        }

        // Safely migrate grave positions from the building to the module
        getModule(GraveyardManagementModule.class).migrateLegacyGravePositions(compound);
    }

    @Override
    public CompoundTag serializeNBT(@NotNull final HolderLookup.Provider provider)
    {
        final CompoundTag compound = super.serializeNBT(provider);

        final ListTag gravesTag = new ListTag();
        for (final Map.Entry<Integer, BlockPos> entry : currentGraves.entrySet())
        {
            final CompoundTag tag = new CompoundTag();
            tag.putInt(TAG_UNDERTAKER, entry.getKey());
            BlockPosUtil.write(tag, TAG_CURRENT_GRAVE, entry.getValue());
            gravesTag.add(tag);
        }
        compound.put(TAG_CURRENT_GRAVES, gravesTag);

        return compound;
    }

    @NotNull
    @Override
    public String getSchematicName()
    {
        return GRAVEYARD;
    }

    @Override
    public int getMaxBuildingLevel()
    {
        return MAX_BUILDING_LEVEL;
    }

    @Override
    public void registerBlockPosition(@NotNull final BlockState state, @NotNull final BlockPos pos, @NotNull final Level world)
    {
        super.registerBlockPosition(state, pos, world);
        getModule(GraveyardManagementModule.class).registerGravePosition(state, pos);
    }
}
