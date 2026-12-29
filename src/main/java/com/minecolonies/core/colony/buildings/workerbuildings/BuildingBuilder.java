package com.minecolonies.core.colony.buildings.workerbuildings;

import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.modules.settings.ISettingKey;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.colony.workorders.IServerWorkOrder;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.client.gui.huts.WindowHutBuilderModule;
import com.minecolonies.core.colony.buildings.AbstractBuildingStructureBuilder;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.modules.settings.BuilderModeSetting;
import com.minecolonies.core.colony.buildings.modules.settings.SettingKey;
import com.minecolonies.core.colony.buildings.modules.settings.StringSetting;
import com.minecolonies.core.colony.buildings.views.AbstractBuildingBuilderView;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import com.minecolonies.api.util.Tuple;
import net.minecraft.world.item.ItemStack;

import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.List;

import static com.minecolonies.api.util.constant.EquipmentLevelConstants.TOOL_LEVEL_WOOD_OR_GOLD;
import static com.minecolonies.api.util.constant.NbtTagConstants.TAG_PURGED_MOBS;
import static com.minecolonies.api.util.constant.TranslationConstants.*;

/**
 * The builders building.
 */
public class BuildingBuilder extends AbstractBuildingStructureBuilder
{
    /**
     * Settings key for the building mode.
     */
    public static final ISettingKey<StringSetting> MODE = new SettingKey<>(StringSetting.class, Identifier.fromNamespaceAndPath(Constants.MOD_ID, "mode"));
    public static final ISettingKey<BuilderModeSetting> BUILDING_MODE = new SettingKey<>(BuilderModeSetting.class, Identifier.fromNamespaceAndPath(Constants.MOD_ID, "buildmode"));

    /**
     * Settings key: whether the builder joins other builders by itself when it has no project.
     */
    public static final ISettingKey<BoolSetting> HELP_BUILDERS = new SettingKey<>(BoolSetting.class, Identifier.fromNamespaceAndPath(Constants.MOD_ID, "helpbuilders"));

    /**
     * Both setting options.
     */
    public static final String MANUAL_SETTING = "com.minecolonies.core.builder.setting.manual";
    public static final String AUTO_SETTING = "com.minecolonies.core.builder.setting.automatic";

    /**
     * The job description.
     */
    private static final String BUILDER = "builder";

    /**
     * NBT tags.
     */
    private static final String TAG_HELPS_BY_ITSELF = "helpsbyitself";
    private static final String TAG_LEFT_ORDER      = "leftorder";

    /**
     * Whether the hut joined the project it helps with by itself. The player's own choice is never undone.
     */
    private boolean helpsByItself = false;

    /**
     * The id of the last project the player took this hut off: it doesn't join that one again by itself. 0 if none.
     */
    private int leftOrder = 0;

    /**
     * Check if the builder purged mobs already at this day.
     */
    private boolean purgedMobsToday = false;

    /**
     * Public constructor of the building, creates an object of the building.
     *
     * @param c the colony.
     * @param l the position.
     */
    public BuildingBuilder(final IColony c, final BlockPos l)
    {
        super(c, l);

        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.pickaxe.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new Tuple<>(1, true));
        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.shovel.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new Tuple<>(1, true));
        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.axe.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new Tuple<>(1, true));
        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.hoe.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new Tuple<>(1, true));
        keepX.put(itemStack -> ItemStackUtils.hasEquipmentLevel(itemStack, ModEquipmentTypes.shears.get(), TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()), new Tuple<>(1, true));
    }

    /**
     * Getter of the schematic name.
     *
     * @return the schematic name.
     */
    @NotNull
    @Override
    public String getSchematicName()
    {
        return BUILDER;
    }

    @Override
    public void onWakeUp()
    {
        this.purgedMobsToday = false;
    }

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        super.deserializeNBT(provider, compound);
        this.purgedMobsToday = compound.getBooleanOr(TAG_PURGED_MOBS, false);
        this.helpsByItself = compound.getBooleanOr(TAG_HELPS_BY_ITSELF, false);
        this.leftOrder = compound.getIntOr(TAG_LEFT_ORDER, 0);
    }

    @Override
    public CompoundTag serializeNBT(@NotNull final HolderLookup.Provider provider)
    {
        final CompoundTag compound = super.serializeNBT(provider);
        compound.putBoolean(TAG_PURGED_MOBS, this.purgedMobsToday);
        compound.putBoolean(TAG_HELPS_BY_ITSELF, this.helpsByItself);
        compound.putInt(TAG_LEFT_ORDER, this.leftOrder);
        return compound;
    }

    /**
     * Set if mobs have been purged by this builder at his hut already today.
     *
     * @param purgedMobsToday true if so.
     */
    public void setPurgedMobsToday(final boolean purgedMobsToday)
    {
        this.purgedMobsToday = purgedMobsToday;
    }

    /**
     * Check if the builder has purged the mobs already.
     *
     * @return true if so.
     */
    public boolean hasPurgedMobsToday()
    {
        return purgedMobsToday;
    }

    /**
     * Checks whether the builder should automatically accept build orders.
     *
     * @return false if he should.
     */
    public boolean getManualMode()
    {
        return getSetting(MODE).getValue().equals(MANUAL_SETTING);
    }

    /**
     * Sets the work order with the given id as the work order for this buildings citizen.
     *
     * @param orderId the id of the work order to select.
     */
    public void setWorkOrder(int orderId, final ServerPlayer serverPlayer)
    {
        final ICitizenData citizen = getModule(BuildingModules.BUILDER_WORK).getFirstCitizen();
        if (citizen == null)
        {
            MessageUtils.format(MESSAGE_WARNING_NO_WORKER_ASSIGNED).sendTo(serverPlayer);
            return;
        }

        IServerWorkOrder wo = getColony().getWorkManager().getWorkOrder(orderId);
        if (!(wo instanceof IBuilderWorkOrder))
        {
            MessageUtils.format(MESSAGE_WARNING_NOTFORBUILDER).sendTo(serverPlayer);
            return;
        }

        if (!wo.getClaimedBy().equals(BlockPos.ZERO))
        {
            MessageUtils.format(MESSAGE_WARNING_ALREADY_CLAIMED).sendTo(serverPlayer);
            return;
        }

        if (hasWorkOrder())
        {
            wo.setClaimedBy(getID());
            getColony().getWorkManager().setDirty(true);
            return;
        }

        if (((IBuilderWorkOrder) wo).canBuildIgnoringDistance(this, this.getPosition(), this.getBuildingLevel()))
        {
            setWorkOrder(wo);
            wo.setClaimedBy(getID());
            getColony().getWorkManager().setDirty(true);
            markDirty();
        }
        else 
        {
            MessageUtils.format(MESSAGE_WARNING_CANNOTBUILD).sendTo(serverPlayer);
        }
    }

    /**
     * Join another builder's hut on the project it is working on.
     *
     * @param orderId      the id of the work order.
     * @param serverPlayer the player asking for it.
     */
    public void startHelping(final int orderId, final ServerPlayer serverPlayer)
    {
        if (getModule(BuildingModules.BUILDER_WORK).getFirstCitizen() == null)
        {
            MessageUtils.format(MESSAGE_WARNING_NO_WORKER_ASSIGNED).sendTo(serverPlayer);
            return;
        }

        if (!(getColony().getWorkManager().getWorkOrder(orderId) instanceof IBuilderWorkOrder wo)
              || !isUnderway(wo))
        {
            MessageUtils.format(MESSAGE_WARNING_HELP_NOT_STARTED).sendTo(serverPlayer);
            return;
        }

        if (wo.isWorkedOnBy(getID()))
        {
            return;
        }

        if (hasWorkOrder() && !isHelping())
        {
            MessageUtils.format(MESSAGE_WARNING_HELP_BUSY).sendTo(serverPlayer);
            return;
        }

        if (wo.getHelpers().size() >= IBuilderWorkOrder.MAX_HELPERS)
        {
            MessageUtils.format(MESSAGE_WARNING_HELP_FULL).sendTo(serverPlayer);
            return;
        }

        if (!wo.canBuildIgnoringDistance(this, this.getPosition(), this.getBuildingLevel()))
        {
            MessageUtils.format(MESSAGE_WARNING_CANNOTBUILD).sendTo(serverPlayer);
            return;
        }

        if (isHelping())
        {
            getColony().getWorkManager().releaseBuilder(getWorkOrder(), getID());
        }
        join(wo, false);
    }

    /**
     * Whether a builder is working on a project right now.
     *
     * @param order the project.
     * @return true if so.
     */
    private boolean isUnderway(final IBuilderWorkOrder order)
    {
        return getColony().getServerBuildingManager().getBuilding(order.getClaimedBy()) instanceof BuildingBuilder lead && lead.getWorkOrder() == order;
    }

    /**
     * Start to help with a project.
     *
     * @param wo       the project.
     * @param byItself if the hut decided this and not the player.
     */
    private void join(final IBuilderWorkOrder wo, final boolean byItself)
    {
        helpsByItself = byItself;
        leftOrder = 0;
        wo.addHelper(getID());
        setWorkOrder(wo);
        setResourceTotal(0);
        setProgressPos(null, null);
        getColony().getWorkManager().setDirty(true);
        markDirty();
    }

    /**
     * Stop helping another hut. The project goes on without this hut.
     *
     * @param orderId the id of the work order.
     */
    public void stopHelping(final int orderId)
    {
        final IServerWorkOrder wo = getColony().getWorkManager().getWorkOrder(orderId);
        if (wo != null && wo.getHelpers().contains(getID()))
        {
            leftOrder = orderId;
            getColony().getWorkManager().releaseBuilder(wo, getID());
            markDirty();
        }
    }

    /**
     * Whether the hut helps with a project because it had nothing else to do. It leaves as soon as there is a project of its own.
     *
     * @return true if so.
     */
    public boolean isHelpingByItself()
    {
        return helpsByItself && isHelping();
    }

    /**
     * Whether the hut may help other huts by itself: the setting is on, the player doesn't pick the projects, and the builder is well.
     *
     * @return true if so.
     */
    public boolean mayHelpByItself()
    {
        final ICitizenData citizen = getModule(BuildingModules.BUILDER_WORK).getFirstCitizen();
        return citizen != null && !citizen.getCitizenDiseaseHandler().isSick() && !getManualMode() && getSetting(HELP_BUILDERS).getValue();
    }

    /**
     * If the hut has nothing to do, join the project underway that has the fewest helpers.
     *
     * @param orders the work orders of the colony, most important first.
     */
    public void helpByItself(final List<IServerWorkOrder> orders)
    {
        // Without its entity (unloaded chunk) the builder can't work, and the others would wait for it.
        if (hasWorkOrder() || !mayHelpByItself() || getModule(BuildingModules.BUILDER_WORK).getFirstCitizen().getEntity().isEmpty())
        {
            return;
        }

        orders.stream()
          .filter(order -> order.getID() != leftOrder && order.getHelpers().size() < IBuilderWorkOrder.MAX_HELPERS && order.canBuild(this))
          .filter(order -> order instanceof IBuilderWorkOrder builderOrder && isUnderway(builderOrder))
          .min(Comparator.comparingInt(order -> order.getHelpers().size()))
          .ifPresent(order -> join((IBuilderWorkOrder) order, true));
    }

    @Override
    public boolean canBeBuiltByBuilder(final int newLevel)
    {
        return getBuildingLevel() + 1 == newLevel;
    }

    @Override
    public boolean canAssignCitizens()
    {
        return true;
    }

    @Override
    public boolean canEat(final ItemStack stack)
    {
        if (requiresResourceForBuilding(stack))
        {
            return false;
        }
        return super.canEat(stack);
    }

    /**
     * Provides a view of the miner building class.
     */
    public static class View extends AbstractBuildingBuilderView
    {
        /**
         * Public constructor of the view, creates an instance of it.
         *
         * @param c the colony.
         * @param l the position.
         */
        public View(final IColonyView c, final BlockPos l)
        {
            super(c, l);
        }

        @NotNull
        @Override
        public BOWindow getWindow()
        {
            return new WindowHutBuilderModule(this);
        }
    }
}
