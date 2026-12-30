package com.minecolonies.core.colony.buildings;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.colony.workorders.IWorkOrder;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.equipment.ModEquipmentTypes;
import com.minecolonies.api.equipment.registry.EquipmentTypeEntry;
import com.minecolonies.api.util.BlockPosUtil;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.Tuple;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.modules.BuildingResourcesModule;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.utils.BuilderBucket;
import com.minecolonies.core.colony.buildings.utils.BuildingBuilderResource;
import com.minecolonies.core.colony.jobs.AbstractJobStructure;
import com.minecolonies.core.entity.ai.workers.AbstractEntityAIStructureWithWorkOrder;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static com.minecolonies.api.util.constant.EquipmentLevelConstants.TOOL_LEVEL_WOOD_OR_GOLD;
import static com.minecolonies.api.util.constant.NbtTagConstants.*;
import static com.minecolonies.core.colony.jobs.AbstractJobStructure.TAG_WORK_ORDER;

/**
 * The structureBuilder building.
 */
public abstract class AbstractBuildingStructureBuilder extends AbstractBuilding
{
    /**
     * The maximum upgrade of the building.
     */
    public static final int MAX_BUILDING_LEVEL = 5;

    /**
     * Progress amount to mark building dirty.
     */
    private static final int COUNT_TO_STORE_POS = 50;

    /**
     * Tag for the total resources of a helping hut.
     */
    private static final String TAG_HELPER_RESOURCE_TOTAL = "helperResourceTotal";

    /**
     * Tags for the progress of each builder in huts where several builders share a build.
     */
    private static final String TAG_BUILDERS       = "builders";
    private static final String TAG_BUILDER_ID     = "id";
    private static final String TAG_RESOURCE_TOTAL = "resourceTotal";

    /**
     * How far a builder is with its part of the build.
     */
    private static final class Progress
    {
        /**
         * Progress position of the builder.
         */
        private BlockPos pos;

        /**
         * Progress stage of the builder.
         */
        private BuildingProgressStage stage;

        /**
         * The progress counter of the builder.
         */
        private int counter = 0;

        /**
         * The amount of resources the builder needs in total for its part.
         */
        private int resourceTotal = 0;
    }

    /**
     * The progress by builder, see {@link #progressKey}.
     */
    private final Map<Integer, Progress> progress = new TreeMap<>();

    /**
     * The work order and its split that the progress belongs to, 0 if not known yet.
     */
    private int splitOrder   = 0;
    private int splitVersion = 0;

    /**
     * all the fluids to be removed in fluids_remove.
     */
    private Map<Integer, List<BlockPos>> fluidsToRemove = new LinkedHashMap<>();

    /**
     * The id of the current workOrder.
     */
    private int workOrderId;

    /**
     * Public constructor of the building, creates an object of the building.
     *
     * @param c the colony.
     * @param l the position.
     */
    public AbstractBuildingStructureBuilder(final IColony c, final BlockPos l)
    {
        super(c, l);
    }

    /**
     * Whether several builders of this hut can work on its build together. Otherwise there is only one progress and one list of materials.
     *
     * @return true if so.
     */
    public boolean isBuiltTogether()
    {
        return false;
    }

    /**
     * The builders of this hut.
     *
     * @return a list, those hired first come first.
     */
    public List<ICitizenData> getBuilders()
    {
        return getFirstModuleOccurance(WorkerBuildingModule.class).getAssignedCitizen();
    }

    /**
     * Get the key under which the progress and the materials of a builder are kept.
     *
     * @param builder the builder.
     * @return its id, or 0 in huts where the builders don't share a build.
     */
    public int progressKey(@Nullable final ICitizenData builder)
    {
        return isBuiltTogether() && builder != null ? builder.getId() : 0;
    }

    /**
     * Get the progress of a builder.
     */
    private Progress progressOf(@Nullable final ICitizenData builder)
    {
        final int key = progressKey(builder);
        Progress result = progress.get(key);
        if (result == null)
        {
            // Saves from before several builders shared a hut have a single entry without a builder.
            result = isBuiltTogether() && progress.containsKey(0) ? progress.remove(0) : new Progress();
            progress.put(key, result);
        }
        return result;
    }

    /**
     * Called by each builder when the build is split in another way: everything that belongs to the old parts is dropped, once for all builders of
     * this hut.
     *
     * @param workOrder the current work order.
     */
    public void updateSplit(@NotNull final IBuilderWorkOrder workOrder)
    {
        if (splitOrder == workOrder.getID() && splitVersion != workOrder.getSplitVersion())
        {
            cancelAllRequestsOfCitizenOrBuilding(null);
            resetNeededResources();
            resetProgress();
            setHutResourceTotal(0);
        }
        splitOrder = workOrder.getID();
        splitVersion = workOrder.getSplitVersion();
    }

    /**
     * Forget the progress of all builders of this hut.
     */
    public void resetProgress()
    {
        progress.clear();
        markDirty();
    }

    /**
     * Getter of the max building level.
     *
     * @return the integer.
     */
    @Override
    public int getMaxBuildingLevel()
    {
        return MAX_BUILDING_LEVEL;
    }

    @Override
    public int buildingRequiresCertainAmountOfItem(final ItemStack stack, final List<ItemStorage> localAlreadyKept, final boolean inventory, final JobEntry jobEntry)
    {
        return buildingRequiresCertainAmountOfItem(stack, localAlreadyKept, inventory, jobEntry, null);
    }

    /**
     * Same as {@link #buildingRequiresCertainAmountOfItem(ItemStack, List, boolean, JobEntry)}, for the inventory of a certain builder.
     *
     * @param builder the builder.
     */
    public int buildingRequiresCertainAmountOfItem(
      final ItemStack stack, final List<ItemStorage> localAlreadyKept, final boolean inventory, final JobEntry jobEntry, @Nullable final ICitizenData builder)
    {
        if (inventory)
        {
            final int hashCode = stack.getComponentsPatch().hashCode();
            final String key = stack.getItem().getDescriptionId() + "-" + hashCode;
            final BuilderBucket bucket = getRequiredResources(builder);
            if (bucket != null && bucket.getResourceMap().containsKey(key))
            {
                final int qtyToKeep = bucket.getResourceMap().get(key);
                if (localAlreadyKept.contains(new ItemStorage(stack)))
                {
                    for (final ItemStorage storage : localAlreadyKept)
                    {
                        if (storage.equals(new ItemStorage(stack)))
                        {
                            if (storage.getAmount() >= qtyToKeep)
                            {
                                return stack.getCount();
                            }
                            final int kept = storage.getAmount();
                            if (qtyToKeep >= kept + stack.getCount())
                            {
                                storage.setAmount(kept + stack.getCount());
                                return 0;
                            }
                            else
                            {
                                storage.setAmount(qtyToKeep);
                                return qtyToKeep - kept - stack.getCount();
                            }
                        }
                    }
                }
                else
                {
                    if (qtyToKeep >= stack.getCount())
                    {
                        localAlreadyKept.add(new ItemStorage(stack));
                        return 0;
                    }
                    else
                    {
                        localAlreadyKept.add(new ItemStorage(stack, qtyToKeep, false));
                        return stack.getCount() - qtyToKeep;
                    }
                }
            }
            if (checkIfShouldKeepEquipment(ModEquipmentTypes.pickaxe.get(), stack, localAlreadyKept)
                  || checkIfShouldKeepEquipment(ModEquipmentTypes.shovel.get(), stack, localAlreadyKept)
                  || checkIfShouldKeepEquipment(ModEquipmentTypes.axe.get(), stack, localAlreadyKept)
                  || checkIfShouldKeepEquipment(ModEquipmentTypes.hoe.get(), stack, localAlreadyKept))
            {
                localAlreadyKept.add(new ItemStorage(stack, 1, true));
                return 0;
            }
        }
        return super.buildingRequiresCertainAmountOfItem(stack, localAlreadyKept, inventory, jobEntry);
    }

    /**
     * Check if certain equipment should be kept or dumped.
     *
     * @param type             the type of the equipment.
     * @param stack            the stack to check.
     * @param localAlreadyKept the already kept stacks.
     * @return true if should keep.
     */
    private boolean checkIfShouldKeepEquipment(final EquipmentTypeEntry type, final ItemStack stack, final List<ItemStorage> localAlreadyKept)
    {
        if (ItemStackUtils.hasEquipmentLevel(stack, type, TOOL_LEVEL_WOOD_OR_GOLD, getMaxEquipmentLevel()))
        {
            for (final ItemStorage storage : localAlreadyKept)
            {
                if (type.getMiningLevel(stack) <= type.getMiningLevel(storage.getItemStack()))
                {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public Map<Predicate<ItemStack>, com.minecolonies.api.util.Tuple<Integer, Boolean>> getRequiredItemsAndAmount()
    {
        final Map<Predicate<ItemStack>, com.minecolonies.api.util.Tuple<Integer, Boolean>> toKeep = new HashMap<>(super.getRequiredItemsAndAmount());

        for (final BuildingBuilderResource stack : getModule(BuildingModules.BUILDING_RESOURCES).getNeededResources().values())
        {
            toKeep.put(itemstack -> ItemStackUtils.compareItemStacksIgnoreStackSize(stack.getItemStack(), itemstack),
              new com.minecolonies.api.util.Tuple<>(stack.getAmount(), true));
        }

        return toKeep;
    }

    @Override
    public ItemStack forceTransferStack(final ItemStack stack, final Level world)
    {
        final ItemStack itemStack = super.forceTransferStack(stack, world);
        if (ItemStackUtils.isEmpty(itemStack))
        {
            this.markDirty();
        }

        return itemStack;
    }

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        super.deserializeNBT(provider, compound);
        progress.clear();
        if (compound.contains(TAG_PROGRESS_POS))
        {
            readProgress(compound, 0);
        }
        for (final Tag builder : compound.getListOrEmpty(TAG_BUILDERS))
        {
            readProgress((CompoundTag) builder, ((CompoundTag) builder).getIntOr(TAG_BUILDER_ID, 0));
        }

        if (compound.contains(TAG_FLUIDS_REMOVE))
        {
            fluidsToRemove.clear();
            ListTag fluidsToRemove = (ListTag) compound.get(TAG_FLUIDS_REMOVE);
            fluidsToRemove.forEach(fluidsRemove -> {
                int y = ((CompoundTag) fluidsRemove).getIntOr(TAG_FLUIDS_REMOVE_Y, 0);
                ListTag positions = (ListTag) ((CompoundTag) fluidsRemove).get(TAG_FLUIDS_REMOVE_POSITIONS);
                final List<BlockPos> fluids = new ArrayList<BlockPos>();
                for (int i = 0; i < positions.size(); i++)
                {
                    fluids.add(BlockPosUtil.readFromListNBT(positions, i));
                }
                this.fluidsToRemove.put(y, fluids);
            });
        }

        if (compound.contains(TAG_HELPER_RESOURCE_TOTAL))
        {
            progressOf(null).resourceTotal = compound.getIntOr(TAG_HELPER_RESOURCE_TOTAL, 0);
        }
        if (compound.contains(TAG_WORK_ORDER))
        {
            this.workOrderId = compound.getIntOr(TAG_WORK_ORDER, 0);
        }
    }

    private void readProgress(final CompoundTag compound, final int key)
    {
        final Progress result = new Progress();
        if (compound.contains(TAG_PROGRESS_POS))
        {
            result.pos = BlockPosUtil.read(compound, TAG_PROGRESS_POS);
            result.stage = BuildingProgressStage.values()[compound.getIntOr(TAG_PROGRESS_STAGE, 0)];
        }
        result.resourceTotal = compound.getIntOr(TAG_RESOURCE_TOTAL, 0);
        progress.put(key, result);
    }

    private static void writeProgress(final CompoundTag compound, final Progress progress)
    {
        if (progress.pos != null)
        {
            BlockPosUtil.write(compound, TAG_PROGRESS_POS, progress.pos);
            compound.putInt(TAG_PROGRESS_STAGE, progress.stage.ordinal());
        }
    }

    @Override
    public CompoundTag serializeNBT(@NotNull final HolderLookup.Provider provider)
    {
        final CompoundTag compound = super.serializeNBT(provider);
        final ListTag builders = new ListTag();
        progress.forEach((key, builderProgress) -> {
            if (key == 0)
            {
                writeProgress(compound, builderProgress);
            }
            else
            {
                final CompoundTag builder = new CompoundTag();
                builder.putInt(TAG_BUILDER_ID, key);
                builder.putInt(TAG_RESOURCE_TOTAL, builderProgress.resourceTotal);
                writeProgress(builder, builderProgress);
                builders.add(builder);
            }
        });
        if (!builders.isEmpty())
        {
            compound.put(TAG_BUILDERS, builders);
        }

        final ListTag fluidsToRemove = new ListTag();
        this.fluidsToRemove.forEach((y, fluids) -> {
            final CompoundTag fluidsRemove = new CompoundTag();
            final ListTag positions = new ListTag();
            fluids.forEach(fluid -> BlockPosUtil.writeToListNBT(positions, fluid));
            fluidsRemove.put(TAG_FLUIDS_REMOVE_POSITIONS, positions);
            fluidsRemove.putInt(TAG_FLUIDS_REMOVE_Y, y);
            fluidsToRemove.add(fluidsRemove);
        });
        compound.put(TAG_FLUIDS_REMOVE, fluidsToRemove);

        if (workOrderId != 0)
        {
            compound.putInt(TAG_WORK_ORDER, workOrderId);
        }

        return compound;
    }

    /**
     * Method to serialize data to send it to the view.
     *
     * @param buf the used ByteBuffer.
     */
    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf, final boolean fullSync)
    {
        super.serializeToView(buf, fullSync);

        // Two full names don't fit into the windows, so several builders go by their first names.
        final List<ICitizenData> builders = getBuilders();
        buf.writeUtf(builders.size() == 1
                       ? builders.get(0).getName()
                       : builders.stream().map(builder -> builder.getName().split(" ")[0]).collect(Collectors.joining(", ")));
    }

    /**
     * Get the needed resources for the current build.
     *
     * @return a new Hashmap.
     */
    public Map<String, BuildingBuilderResource> getNeededResources()
    {
        return getModule(BuildingModules.BUILDING_RESOURCES).getNeededResources();
    }

    /**
     * Get the resources one builder needs for its part of the current build.
     *
     * @param builder the builder.
     * @return an unmodifiable map.
     */
    public Map<String, BuildingBuilderResource> getNeededResources(@Nullable final ICitizenData builder)
    {
        return getModule(BuildingModules.BUILDING_RESOURCES).getNeededResources(builder);
    }

    /**
     * Get the batch of resources a builder works with right now.
     *
     * @param builder the builder.
     * @return the bucket.
     */
    @Nullable
    public BuilderBucket getRequiredResources(@Nullable final ICitizenData builder)
    {
        return getModule(BuildingModules.BUILDING_RESOURCES).getRequiredResources(builder);
    }

    /**
     * Check if the resources are in the current bucket of a builder.
     *
     * @param stack   the stack to check.
     * @param builder the builder.
     * @return true if so.
     */
    public boolean hasResourceInBucket(final ItemStack stack, @Nullable final ICitizenData builder)
    {
        final int hashCode = stack.getComponentsPatch().hashCode();
        final String key = stack.getItem().getDescriptionId() + "-" + hashCode;
        final BuilderBucket bucket = getRequiredResources(builder);
        return bucket != null && bucket.getResourceMap().containsKey(key);
    }

    /**
     * Add a new resource to the needed list.
     *
     * @param res     the resource.
     * @param amount  the amount.
     * @param builder the builder that needs it.
     */
    public void addNeededResource(@Nullable final ItemStack res, final int amount, @Nullable final ICitizenData builder)
    {
        if (res != null)
        {
            final ItemStack copy = res.copy();
            copy.setCount(1);
            getModule(BuildingModules.BUILDING_RESOURCES).addNeededResource(copy, amount, builder);
            this.markDirty();
        }
    }

    /**
     * Reduce a resource of the needed list.
     *
     * @param res     the resource.
     * @param amount  the amount.
     * @param builder the builder that needs it.
     */
    public void reduceNeededResource(final ItemStack res, final int amount, @Nullable final ICitizenData builder)
    {
        getModule(BuildingModules.BUILDING_RESOURCES).reduceNeededResource(res, amount, builder);
        this.markDirty();
    }

    /**
     * Resets the needed resources of one builder completely.
     *
     * @param builder the builder.
     */
    public void resetNeededResources(@Nullable final ICitizenData builder)
    {
        getModule(BuildingModules.BUILDING_RESOURCES).resetNeededResources(builder);
        this.markDirty();
    }

    /**
     * Resets the needed resources of all builders completely.
     */
    public void resetNeededResources()
    {
        getModule(BuildingModules.BUILDING_RESOURCES).resetNeededResources();
        this.markDirty();
    }

    /**
     * Check if the structureBuilder requires a certain ItemStack for the current construction.
     *
     * @param stack the stack to test.
     * @return true if so.
     */
    public boolean requiresResourceForBuilding(final ItemStack stack)
    {
        return getModule(BuildingModules.BUILDING_RESOURCES).requiresResourceForBuilding(stack);
    }

    /**
     * Set the progress position of a builder.
     *
     * @param blockPos the last blockPos.
     * @param stage    the stage to set.
     * @param builder  the builder.
     */
    public void setProgressPos(final BlockPos blockPos, final BuildingProgressStage stage, @Nullable final ICitizenData builder)
    {
        final Progress current = progressOf(builder);
        current.pos = blockPos;
        if (current.counter > COUNT_TO_STORE_POS || blockPos == null || stage != current.stage)
        {
            this.markDirty();
            current.counter = 0;
        }
        else
        {
            current.counter++;
        }
        current.stage = stage;
    }

    /**
     * Getter for the progress position of a builder.
     *
     * @param builder the builder.
     * @return the current progress and stage.
     */
    @Nullable
    public Tuple<BlockPos, BuildingProgressStage> getProgress(@Nullable final ICitizenData builder)
    {
        final Progress current = progressOf(builder);
        return current.pos == null ? null : new Tuple<>(current.pos, current.stage);
    }

    /**
     * Batch size to request for resources, used by the Miner to get multiple nodes of supplies
     */
    public int getResourceBatchMultiplier()
    {
        return 1;
    }

    /**
     * Getter for the blocks to be removed in fluids_remove.
     *
     * @return the blocks to be removed in fluids_remove.
     */
    public Map<Integer, List<BlockPos>> getFluidsToRemove()
    {
        return fluidsToRemove;
    }

    /**
     * Check or request if the contents of a specific batch are in the inventory of the building. This ignores the worker inventory (that is remaining stuff from previous rounds,
     * or already belongs to another bucket)
     *
     * @param requiredResources the bucket to check and request.
     * @param worker            the worker.
     */
    public void checkOrRequestBucket(@Nullable final BuilderBucket requiredResources, final ICitizenData worker)
    {
        getFirstModuleOccurance(BuildingResourcesModule.class).checkOrRequestBucket(requiredResources, worker);
    }

    /**
     * Go to the next stage.
     */
    public void nextStage()
    {
        getFirstModuleOccurance(BuildingResourcesModule.class).nextStage();
    }

    /**
     * Go on to a certain stage, for builders who work together. Does nothing if the hut is there already.
     *
     * @param stage the number of stages that are done.
     */
    public void advanceToStage(final int stage)
    {
        getFirstModuleOccurance(BuildingResourcesModule.class).advanceToStage(stage);
    }

    /**
     * Set the total number of stages.
     * @param total the total.
     */
    public void setTotalStages(final int total)
    {
        getFirstModuleOccurance(BuildingResourcesModule.class).setTotalStages(total);
    }

    /**
     * Return the next bucket a builder will work on.
     *
     * @param builder the builder.
     * @return the next bucket or null if there is none.
     */
    @Nullable
    public BuilderBucket getNextBucket(@Nullable final ICitizenData builder)
    {
        return getFirstModuleOccurance(BuildingResourcesModule.class).getNextBucket(builder);
    }

    /**
     * Handle workorder cancellation, reset requests and progress.
     * @param workOrder the cancelled workorder.
     */
    public void onWorkOrderCancellation(final IWorkOrder workOrder)
    {
        if (workOrderId != workOrder.getID())
        {
            return;
        }
        for (final ICitizenData citizen : getAllAssignedCitizen())
        {
            if (citizen.getJob() instanceof AbstractJobStructure<?, ?> abstractJobStructure)
            {
                this.cancelAllRequestsOfCitizenOrBuilding(citizen);
                if (abstractJobStructure.getWorkerAI() instanceof AbstractEntityAIStructureWithWorkOrder<?, ?> abstractEntityAIStructure)
                {
                    abstractEntityAIStructure.resetCurrentStructure();
                }
            }
        }

        setWorkOrder(null);
        resetNeededResources();
        resetProgress();
        this.cancelAllRequestsOfCitizenOrBuilding(null);
    }

    /**
     * Get the Work Order ID for this Job.
     *
     * @return UUID of the Work Order claimed by this Job, or null
     */
    private int getWorkOrderId()
    {
        return workOrderId;
    }

    /**
     * Does this job have a Work Order it has claimed?
     *
     * @return true if there is a Work Order claimed by this Job
     */
    public boolean hasWorkOrder()
    {
        if (workOrderId == 0 || getWorkOrder() == null)
        {
            workOrderId = 0;
            return false;
        }
        return true;
    }


    /**
     * Get the Work Order for the Job. Warning: WorkOrder is not cached
     *
     * @return WorkOrderBuildDecoration for the Build
     */
    public IBuilderWorkOrder getWorkOrder()
    {
        final @Nullable IBuilderWorkOrder workOrder = getColony().getWorkManager().getWorkOrder(workOrderId, IBuilderWorkOrder.class);
        if (workOrder == null)
        {
            return null;
        }
        else if (!workOrder.isWorkedOnBy(getID()))
        {
            workOrderId = 0;
            return null;
        }
        return workOrder;
    }

    /**
     * Set a Work Order for this Job.
     *
     * @param order Work Order to associate with this job, or null
     */
    public void setWorkOrder(@Nullable final IWorkOrder order)
    {
        if (order == null)
        {
            workOrderId = 0;
            resetNeededResources();
        }
        else
        {
            workOrderId = order.getID();
        }
    }

    /**
     * Whether this hut helps another hut with its current work order.
     *
     * @return true if so.
     */
    public boolean isHelping()
    {
        final IBuilderWorkOrder workOrder = getWorkOrder();
        return workOrder != null && !workOrder.getClaimedBy().equals(getID());
    }

    /**
     * Get the amount of resources this hut needs in total for its part of the current work order.
     *
     * @return the amount.
     */
    public int getResourceTotal()
    {
        final IBuilderWorkOrder workOrder = getWorkOrder();
        if (workOrder == null)
        {
            return 0;
        }
        return isHelping() ? progress.values().stream().mapToInt(part -> part.resourceTotal).sum() : workOrder.getAmountOfResources();
    }

    /**
     * Get the amount of resources a builder needs in total for its part of the current work order.
     *
     * @param builder the builder.
     * @return the amount.
     */
    public int getResourceTotal(@Nullable final ICitizenData builder)
    {
        final IBuilderWorkOrder workOrder = getWorkOrder();
        if (workOrder == null)
        {
            return 0;
        }
        // The work order knows it for a builder who works alone.
        return isHelping() || workOrder.isSplit() ? progressOf(builder).resourceTotal : workOrder.getAmountOfResources();
    }

    /**
     * Set the amount of resources a builder needs in total for its part of the current work order.
     *
     * @param total   the amount.
     * @param builder the builder.
     */
    public void setResourceTotal(final int total, @Nullable final ICitizenData builder)
    {
        progressOf(builder).resourceTotal = total;
        setHutResourceTotal(progress.values().stream().mapToInt(part -> part.resourceTotal).sum());
        markDirty();
    }

    private void setHutResourceTotal(final int total)
    {
        final IBuilderWorkOrder workOrder = getWorkOrder();
        if (workOrder != null && !isHelping())
        {
            workOrder.setAmountOfResources(total);
        }
    }

    /**
     * Do final completion when the Job's current work is complete.
     */
    public void complete(ICitizenData citizen)
    {
        getWorkOrder().onCompleted(colony, citizen);
        setWorkOrder(null);
    }

    /**
     * @deprecated
     * Set workorder ID. Only for backwards compatibility.
     * @param id the work order id.
     */
    public void setWorkOrderId(final int id)
    {
        this.workOrderId = id;
    }
}
