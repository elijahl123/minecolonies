package com.minecolonies.core.colony.buildings.modules;

import com.google.common.collect.ImmutableList;
import com.google.common.reflect.TypeToken;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.AbstractBuildingModule;
import com.minecolonies.api.colony.buildings.modules.IPersistentModule;
import com.minecolonies.api.colony.jobs.IJobWithExternalWorkStations;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.Tuple;
import com.minecolonies.api.util.Utils;
import com.minecolonies.core.colony.buildings.AbstractBuildingStructureBuilder;
import com.minecolonies.core.colony.buildings.utils.BuilderBucket;
import com.minecolonies.core.colony.buildings.utils.BuildingBuilderResource;
import com.minecolonies.core.colony.jobs.AbstractJobStructure;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

import static com.minecolonies.api.util.constant.NbtTagConstants.TAG_CURR_STAGE;
import static com.minecolonies.api.util.constant.NbtTagConstants.TAG_TOTAL_STAGES;

/**
 * The structureBuilder building.
 */
public class BuildingResourcesModule extends AbstractBuildingModule implements IPersistentModule
{
    /**
     * What one builder needs for its part of a build.
     */
    private static final class Materials
    {
        /**
         * Contains all resources needed for a certain build.
         */
        private final Map<String, BuildingBuilderResource> neededResources = new LinkedHashMap<>();

        /**
         * The different possible buckets.
         */
        private final Deque<BuilderBucket> buckets = new ArrayDeque<>();
    }

    /**
     * The materials by builder, see {@link AbstractBuildingStructureBuilder#progressKey}.
     */
    private final Map<Integer, Materials> materials = new TreeMap<>();

    /**
     * Total amount of stages.
     */
    private int totalStages  = 0;
    private int currentStage = 0;

    @Override
    public void deserializeNBT(@NotNull final HolderLookup.Provider provider, final CompoundTag compound)
    {
        currentStage = compound.getIntOr(TAG_CURR_STAGE, 0);
        totalStages = compound.getIntOr(TAG_TOTAL_STAGES, 0);
    }

    @Override
    public void serializeNBT(@NotNull final HolderLookup.Provider provider, CompoundTag compound)
    {
        compound.putInt(TAG_TOTAL_STAGES, totalStages);
        compound.putInt(TAG_CURR_STAGE, currentStage);
    }

    /**
     * Method to serialize data to send it to the view.
     *
     * @param buf the used ByteBuffer.
     */
    @Override
    public void serializeToView(@NotNull final RegistryFriendlyByteBuf buf)
    {
        final Map<String, BuildingBuilderResource> neededResources = getNeededResources();
        updateAvailableResources(neededResources.values());
        buf.writeInt(neededResources.size());
        double qty = 0;
        for (@NotNull final BuildingBuilderResource resource : neededResources.values())
        {
            Utils.serializeCodecMess(buf, resource.getItemStack());
            buf.writeInt(resource.getAvailable());
            buf.writeInt(resource.getAmount());
            qty += resource.getAmount();
        }

        final Set<ICitizenData> set = building.getAllAssignedCitizen();
        final ICitizenData data = set.isEmpty() ? null : set.iterator().next();
        if (data != null && data.getJob() instanceof AbstractJobStructure)
        {
            final IBuilderWorkOrder workOrder = ((AbstractBuildingStructureBuilder) building).getWorkOrder();
            if (workOrder != null)
            {
                buf.writeInt(workOrder.getID());
                final int total = ((AbstractBuildingStructureBuilder) building).getResourceTotal();
                buf.writeDouble(total == 0 ? 0 : qty / total);
                buf.writeInt(totalStages);
                buf.writeInt(currentStage);
                return;
            }
        }

        buf.writeInt(-1);
        buf.writeDouble(0.0);
        buf.writeInt(0);
        buf.writeInt(0);
    }

    /**
     * Update the available resources.
     * <p>
     * which are needed for the build and in the structureBuilder's chest or inventory
     */
    private void updateAvailableResources(final Collection<BuildingBuilderResource> resources)
    {
        final Collection<ICitizenData> workers = building.getAllAssignedCitizen().stream().filter(citizen -> citizen.getEntity().isPresent()).toList();
        if (workers.isEmpty())
        {
            return;
        }

        for (@NotNull final BuildingBuilderResource resource : resources)
        {
            final Predicate<ItemStack> matches = stack -> ItemStackUtils.compareItemStacksIgnoreStackSize(stack, resource.getItemStack(), true, true);
            resource.setAvailable(0);

            final Set<IBuilding> stations = new HashSet<>();
            for (final ICitizenData worker : workers)
            {
                resource.addAvailable(InventoryUtils.getItemCountInItemHandler(worker.getInventory(), matches));
                if (worker.getJob() instanceof final IJobWithExternalWorkStations jobExternalStations)
                {
                    stations.addAll(jobExternalStations.getWorkStations());
                }
            }

            if (building.getTileEntity() != null)
            {
                resource.addAvailable(InventoryUtils.getItemCountInItemHandler(building.getItemHandlerCap(), matches));
            }

            for (final IBuilding station : stations)
            {
                resource.addAvailable(InventoryUtils.getItemCountInItemHandler(station.getItemHandlerCap(), matches));
            }
        }
    }

    /**
     * Get what a builder needs.
     *
     * @param builder the builder, null for huts where the builders don't share a build.
     * @return the materials, never null.
     */
    private Materials materialsOf(@Nullable final ICitizenData builder)
    {
        return materials.computeIfAbsent(((AbstractBuildingStructureBuilder) building).progressKey(builder), key -> new Materials());
    }

    /**
     * Get the needed resources of all builders for the current build.
     *
     * @return an unmodifiable map.
     */
    public Map<String, BuildingBuilderResource> getNeededResources()
    {
        if (materials.size() == 1)
        {
            return Collections.unmodifiableMap(materials.values().iterator().next().neededResources);
        }

        final Map<String, BuildingBuilderResource> all = new LinkedHashMap<>();
        for (final Materials part : materials.values())
        {
            part.neededResources.forEach((key, resource) -> {
                final BuildingBuilderResource sum = all.get(key);
                if (sum == null)
                {
                    all.put(key, new BuildingBuilderResource(resource.getItemStack(), resource.getAmount()));
                }
                else
                {
                    sum.setAmount(sum.getAmount() + resource.getAmount());
                }
            });
        }
        return Collections.unmodifiableMap(all);
    }

    /**
     * Get the resources one builder needs for its part of the current build.
     *
     * @param builder the builder.
     * @return an unmodifiable map.
     */
    public Map<String, BuildingBuilderResource> getNeededResources(@Nullable final ICitizenData builder)
    {
        return Collections.unmodifiableMap(materialsOf(builder).neededResources);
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
        final Tuple<BlockPos, BuildingProgressStage> progress = ((AbstractBuildingStructureBuilder) building).getProgress(builder);
        return progress == null || progress.getB() == BuildingProgressStage.CLEAR ? null : materialsOf(builder).buckets.peekFirst();
    }

    /**
     * The batches of materials a builder still needs, the current one first. Unlike {@link #getRequiredResources(ICitizenData)} this also has them
     * while the site is being cleared.
     *
     * @param builder the builder.
     * @return an unmodifiable view.
     */
    public Collection<BuilderBucket> getBuckets(@Nullable final ICitizenData builder)
    {
        return Collections.unmodifiableCollection(materialsOf(builder).buckets);
    }

    /**
     * Get the resource from the identifier.
     *
     * @param res     the resource to get.
     * @param builder the builder that needs it.
     * @return the resource.
     */
    public BuildingBuilderResource getResourceFromIdentifier(final String res, @Nullable final ICitizenData builder)
    {
        return materialsOf(builder).neededResources.get(res);
    }

    /**
     * Get the key of a resource.
     *
     * @param stack the resource.
     * @return the key in the maps of needed resources and the buckets.
     */
    private static String keyOf(final ItemStack stack)
    {
        return stack.getItem().getDescriptionId() + "-" + stack.getComponentsPatch().hashCode();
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
        if (ItemStackUtils.isEmpty(res) || amount == 0)
        {
            return;
        }
        final Materials part = materialsOf(builder);
        final Deque<BuilderBucket> buckets = part.buckets;
        final String key = keyOf(res);
        BuildingBuilderResource resource = part.neededResources.get(key);
        if (resource == null)
        {
            resource = new BuildingBuilderResource(res, amount);
        }
        else
        {
            resource.setAmount(resource.getAmount() + amount);
        }
        part.neededResources.put(key, resource);

        BuilderBucket last = buckets.isEmpty() ? null : buckets.removeLast();

        final int stacks = (int) Math.ceil((double) amount / res.getMaxStackSize());
        final int max = (builder == null ? building.getAllAssignedCitizen().iterator().next() : builder).getInventory().getSlots() - 9;

        if (last == null || last.getTotalStacks() >= max || last.getTotalStacks() + stacks >= max)
        {
            if (last != null)
            {
                buckets.add(last);
            }
            last = new BuilderBucket();

            last.setTotalStacks(stacks);
            last.addOrAdjustResource(key, amount);
            buckets.add(last);
        }
        else
        {
            int currentQty = last.getResourceMap().getOrDefault(key, 0);
            final int currentStacks = (int) Math.ceil((double) currentQty / res.getMaxStackSize());
            final int newStacks = (int) Math.ceil((double) (currentQty + amount) / res.getMaxStackSize());
            final Map<String, Integer> map = last.getResourceMap();
            last.setTotalStacks(last.getTotalStacks() + newStacks - currentStacks);
            last.addOrAdjustResource(key, currentQty + amount);
            buckets.add(last);
        }

        this.markDirty();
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
        final Materials part = materialsOf(builder);
        final String name = keyOf(res);

        final BuilderBucket last = getRequiredResources(builder);

        if (last != null)
        {
            final Map<String, Integer> map = last.getResourceMap();
            if (map.containsKey(name))
            {
                int qty = map.get(name) - amount;
                if (qty > 0)
                {
                    last.addOrAdjustResource(name, map.get(name) - amount);
                }
                else
                {
                    last.removeResources(name);
                }
            }

            if (map.isEmpty())
            {
                part.buckets.remove();
            }
        }

        int preAmount = 0;
        if (part.neededResources.containsKey(name))
        {
            preAmount = part.neededResources.get(name).getAmount();
        }

        if (preAmount - amount <= 0)
        {
            part.neededResources.remove(name);
        }
        else
        {
            part.neededResources.get(name).setAmount(preAmount - amount);
        }
        this.markDirty();
    }

    /**
     * Resets the needed resources of all builders completely.
     */
    public void resetNeededResources()
    {
        materials.clear();
        this.markDirty();
    }

    /**
     * Resets the needed resources of one builder completely.
     *
     * @param builder the builder.
     */
    public void resetNeededResources(@Nullable final ICitizenData builder)
    {
        materials.remove(((AbstractBuildingStructureBuilder) building).progressKey(builder));
        this.markDirty();
    }

    /**
     * Check if a builder requires a certain ItemStack for the current construction.
     *
     * @param stack the stack to test.
     * @return true if so.
     */
    public boolean requiresResourceForBuilding(final ItemStack stack)
    {
        final String key = keyOf(stack);
        return materials.values().stream().anyMatch(part -> part.neededResources.containsKey(key));
    }

    /**
     * How many of the items in the hut are for the current batches of the other builders.
     *
     * @param key    the key of the item.
     * @param stack  the item.
     * @param worker the builder that asks.
     * @return the amount that the others still have to pick up.
     */
    private int neededByOthers(final String key, final ItemStack stack, final ICitizenData worker)
    {
        int amount = 0;
        if (materials.size() > 1)
        {
            for (final ICitizenData other : ((AbstractBuildingStructureBuilder) building).getBuilders())
            {
                final BuilderBucket bucket = other.getId() == worker.getId() ? null : getRequiredResources(other);
                final int needed = bucket == null ? 0 : bucket.getResourceMap().getOrDefault(key, 0);
                if (needed > 0)
                {
                    amount += Math.max(0,
                      needed - InventoryUtils.getItemCountInItemHandler(other.getInventory(), item -> ItemStackUtils.compareItemStacksIgnoreStackSize(item, stack)));
                }
            }
        }
        return amount;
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
        if (requiredResources == null)
        {
            return;
        }

        final ImmutableList<IRequest<? extends Stack>> list = building.getOpenRequestsOfType(-1, TypeToken.of(Stack.class));
        final Map<ItemStorage, Integer> requestedItems = new HashMap<>();
        for (final IRequest<? extends Stack> request : list)
        {
            requestedItems.merge(new ItemStorage(request.getRequest().getStack()), request.getRequest().getCount(), Integer::sum);
        }

        for (final Map.Entry<String, Integer> entry : requiredResources.getResourceMap().entrySet())
        {
            final ItemStorage itemStack = getResourceFromIdentifier(entry.getKey(), worker);
            if (itemStack == null)
            {
                continue;
            }

            // Another builder of this hut may need some of what is there or on its way.
            final int others = neededByOthers(entry.getKey(), itemStack.getItemStack(), worker);
            final int present = InventoryUtils.hasBuildingEnoughElseCount(building,
              stack -> ItemStackUtils.compareItemStacksIgnoreStackSize(stack, itemStack.getItemStack()), entry.getValue() + others);
            int count = Math.max(0, present - others);

            if (count >= entry.getValue())
            {
                continue;
            }

            count += InventoryUtils.getItemCountInItemHandler(worker.getInventory(), stack -> ItemStackUtils.compareItemStacksIgnoreStackSize(stack, itemStack.getItemStack()));
            if (count >= entry.getValue())
            {
                continue;
            }

            int requestCount = entry.getValue() - count;
            final Integer requested = requestedItems.get(new ItemStorage(itemStack.getItemStack()));
            if (requested != null)
            {
                final int requestedByOthers = Math.max(0, others - present);
                if (requestedByOthers == 0 || requested >= requestCount + requestedByOthers)
                {
                    continue;
                }
                requestCount = Math.min(requestCount, requestCount + requestedByOthers - requested);
            }

            building.createRequest(new Stack(itemStack.getItemStack(), requestCount * ((AbstractBuildingStructureBuilder) building).getResourceBatchMultiplier(), 1), true);
        }
    }

    /**
     * Go to the next stage.
     */
    public void nextStage()
    {
        if (this.currentStage + 1 > totalStages)
        {
            totalStages++;
        }
        this.currentStage++;
    }

    /**
     * Go on to a certain stage, for builders who work together. Does nothing if the hut is there already.
     *
     * @param stage the number of stages that are done.
     */
    public void advanceToStage(final int stage)
    {
        while (this.currentStage < stage)
        {
            nextStage();
        }
    }

    /**
     * Set the total number of stages.
     *
     * @param total the total.
     */
    public void setTotalStages(final int total)
    {
        this.totalStages = total;
        this.currentStage = 0;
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
        return materialsOf(builder).buckets.stream().skip(1).findFirst().orElse(null);
    }
}
