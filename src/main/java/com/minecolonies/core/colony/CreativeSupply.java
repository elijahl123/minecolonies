package com.minecolonies.core.colony;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.Tool;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.api.util.WorldUtil;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.modules.BuildingResourcesModule;
import com.minecolonies.core.colony.buildings.utils.BuilderBucket;
import com.minecolonies.core.colony.buildings.utils.BuildingBuilderResource;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * Hands items to the colony on behalf of a player: materials out of nothing for builders while a player is in creative mode, and the answer to
 * a single request, from the player's inventory in survival mode.
 */
public final class CreativeSupply
{
    /**
     * Slots of a builder's hut kept free when more than the current batch of materials is put into it.
     */
    private static final int FREE_SLOTS = 9;

    /**
     * How many batches of materials the automatic supply looks ahead. The builder itself also asks for this one and the next.
     */
    private static final int BATCHES_AHEAD = 2;

    /**
     * What became of a request.
     */
    public enum Result
    {
        DONE,
        /**
         * The request isn't open anymore, or doesn't ask for items.
         */
        NOT_OPEN,
        /**
         * The player has nothing that fits.
         */
        NO_ITEMS,
        /**
         * The building has no room left.
         */
        FULL
    }

    private CreativeSupply()
    {
    }

    /**
     * Whether builders get their materials by themselves right now.
     *
     * @param colony the colony.
     * @return true if the setting is on and a creative mode player who may manage the colony is around.
     */
    public static boolean isActive(@NotNull final Colony colony)
    {
        return colony.getSettings().getSettingValueOrDefault(BuildingTownHall.CREATIVE_SUPPLY, false)
            && colony.getWorld() instanceof final ServerLevel level
            && level.players().stream().anyMatch(player -> player.isCreative() && colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS));
    }

    /**
     * Regular check of the automatic supply.
     *
     * @param colony the colony.
     */
    public static void tick(@NotNull final Colony colony)
    {
        if (isActive(colony))
        {
            for (final BuildingBuilder hut : builderHuts(colony))
            {
                supply(hut, false);
            }
        }
    }

    /**
     * The builder's huts of a colony which have a builder.
     *
     * @param colony the colony.
     * @return a new list.
     */
    public static List<BuildingBuilder> builderHuts(@NotNull final IColony colony)
    {
        final List<BuildingBuilder> huts = new ArrayList<>();
        for (final IBuilding building : colony.getServerBuildingManager().getBuildings().values())
        {
            if (building instanceof final BuildingBuilder hut && !hut.getBuilders().isEmpty())
            {
                huts.add(hut);
            }
        }
        return huts;
    }

    /**
     * Create what a builder's hut needs: materials for its project, and whatever the builder asked for, such as tools.
     *
     * @param hut          the hut.
     * @param wholeProject true for the materials of the whole project as far as there is room, false for the next batches only.
     * @return true if the hut has all that was looked at, false if it is too full.
     */
    public static boolean supply(@NotNull final BuildingBuilder hut, final boolean wholeProject)
    {
        if (hut.getBuilders().isEmpty() || !WorldUtil.isBlockLoaded(hut.getColony().getWorld(), hut.getPosition()))
        {
            return true;
        }

        boolean complete = supplyProject(hut, wholeProject);

        final List<IRequest<?>> requests = new ArrayList<>(hut.getOpenRequests(-1));
        hut.getBuilders().forEach(builder -> requests.addAll(hut.getOpenRequests(builder.getId())));
        for (final IRequest<?> request : requests)
        {
            complete &= create(hut, request) != Result.FULL;
        }
        return complete;
    }

    /**
     * Fill the hut with materials for the project it works on.
     */
    private static boolean supplyProject(final BuildingBuilder hut, final boolean wholeProject)
    {
        final BuildingResourcesModule module = hut.getModule(BuildingModules.BUILDING_RESOURCES);
        // Of each item, what is in the hut and what each builder carries, without what an earlier batch uses up.
        final Map<String, Integer> present = new HashMap<>();
        final Map<ICitizenData, Map<String, Integer>> carried = new HashMap<>();
        final List<ICitizenData> builders = hut.getBuilders();
        final int batches = builders.stream().mapToInt(builder -> module.getBuckets(builder).size()).max().orElse(0);
        boolean complete = true;
        boolean changed = false;
        for (int batch = 0; batch < (wholeProject ? batches : Math.min(batches, BATCHES_AHEAD)); batch++)
        {
            for (final ICitizenData builder : builders)
            {
                final BuilderBucket bucket = module.getBuckets(builder).stream().skip(batch).findFirst().orElse(null);
                if (bucket == null)
                {
                    continue;
                }

                for (final Map.Entry<String, Integer> entry : bucket.getResourceMap().entrySet())
                {
                    final BuildingBuilderResource resource = module.getResourceFromIdentifier(entry.getKey(), builder);
                    if (resource == null)
                    {
                        continue;
                    }

                    final ItemStack stack = resource.getItemStack();
                    final Predicate<ItemStack> matches = other -> ItemStackUtils.compareItemStacksIgnoreStackSize(other, stack);
                    int missing = entry.getValue();
                    missing -= take(carried.computeIfAbsent(builder, key -> new HashMap<>()), entry.getKey(), missing,
                        () -> InventoryUtils.getItemCountInItemHandler(builder.getInventory(), matches));
                    missing -= take(present, entry.getKey(), missing, () -> InventoryUtils.getCountFromBuilding(hut, matches));
                    if (missing <= 0)
                    {
                        continue;
                    }

                    int amount = missing;
                    if (batch > 0)
                    {
                        // The current batches may use every slot, the ones after them leave room for what the builders bring back.
                        amount = Math.min(missing, Math.max(0, InventoryUtils.countEmptySlotsInBuilding(hut) - FREE_SLOTS) * stack.getMaxStackSize());
                    }

                    final int added = amount <= 0 ? 0 : amount - InventoryUtils.transferItemStackToBuilding(hut, stack, amount);
                    changed |= added > 0;
                    complete &= added == missing;
                }
            }
        }

        if (changed)
        {
            hut.markDirty();
        }
        return complete;
    }

    /**
     * Use up items that are there already.
     *
     * @param left   what is left of each item.
     * @param key    the item.
     * @param wanted how many to take.
     * @param count  counts the item if that wasn't done yet.
     * @return how many there were.
     */
    private static int take(final Map<String, Integer> left, final String key, final int wanted, final IntSupplier count)
    {
        final int available = left.computeIfAbsent(key, ignored -> count.getAsInt());
        final int taken = Math.min(available, wanted);
        left.put(key, available - taken);
        return taken;
    }

    /**
     * Whether a request still waits for its items.
     */
    private static boolean isOpen(@Nullable final IRequest<?> request)
    {
        return request != null && request.getRequest() instanceof IDeliverable && request.getState().ordinal() < RequestState.RESOLVED.ordinal();
    }

    /**
     * Create the items of a request in the building that asked for them.
     *
     * @param building the building.
     * @param request  the request.
     * @return what happened.
     */
    private static Result create(final IBuilding building, @Nullable final IRequest<?> request)
    {
        if (!isOpen(request))
        {
            return Result.NOT_OPEN;
        }

        final IDeliverable deliverable = (IDeliverable) request.getRequest();
        final ItemStack stack = example(request, deliverable);
        if (stack.isEmpty())
        {
            return Result.NO_ITEMS;
        }

        final int missing =
            deliverable.getCount() - InventoryUtils.getCountFromBuilding(building, other -> ItemStackUtils.compareItemStacksIgnoreStackSize(other, stack));
        final int left = missing <= 0 ? 0 : InventoryUtils.transferItemStackToBuilding(building, stack, missing);
        return finish(building, request, stack, deliverable.getCount() - left);
    }

    /**
     * The item to create for a request: the best tool the building may use, otherwise the first item that fits.
     */
    private static ItemStack example(final IRequest<?> request, final IDeliverable deliverable)
    {
        final List<ItemStack> fitting = request.getDisplayStacks().stream().filter(stack -> !stack.isEmpty() && deliverable.matches(stack)).toList();
        if (fitting.isEmpty())
        {
            return ItemStack.EMPTY;
        }
        return deliverable instanceof final Tool tool
            ? fitting.stream().max(Comparator.comparingInt(stack -> tool.getEquipmentType().getMiningLevel(stack))).orElseThrow()
            : fitting.getFirst();
    }

    /**
     * Mark a request as done once its items are in the building.
     */
    private static Result finish(final IBuilding building, final IRequest<?> request, final ItemStack stack, final int amount)
    {
        if (amount <= 0)
        {
            return Result.FULL;
        }
        // Items that arrive in a building may already have settled the request.
        if (isOpen(building.getColony().getRequestManager().getRequestForToken(request.getId())))
        {
            building.getColony().getRequestManager().overruleRequest(request.getId(), stack.copyWithCount(amount));
        }
        building.markDirty();
        return Result.DONE;
    }

    /**
     * Give a request what it asks for: items out of nothing in creative mode, items from the player's inventory otherwise.
     *
     * @param player the player.
     * @param colony the colony.
     * @param token  the request.
     * @return what happened.
     */
    public static Result fulfill(@NotNull final ServerPlayer player, @NotNull final IColony colony, @NotNull final IToken<?> token)
    {
        final IRequest<?> request = colony.getRequestManager().getRequestForToken(token);
        final IBuilding building =
            request == null ? null : colony.getServerBuildingManager().getBuilding(request.getRequester().getLocation().getInDimensionLocation());
        if (building == null || !isOpen(request) || !WorldUtil.isBlockLoaded(colony.getWorld(), building.getPosition()))
        {
            return Result.NOT_OPEN;
        }

        if (player.isCreative())
        {
            return create(building, request);
        }

        final IDeliverable deliverable = (IDeliverable) request.getRequest();
        final Inventory inventory = player.getInventory();
        ItemStack given = ItemStack.EMPTY;
        int amount = 0;
        // Only the hotbar and the main inventory: nobody wants to hand over the armor they wear.
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE && amount < deliverable.getCount(); slot++)
        {
            final ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !(given.isEmpty() ? deliverable.matches(stack) : ItemStack.isSameItemSameComponents(given, stack)))
            {
                continue;
            }

            given = stack.copy();
            final int offered = Math.min(stack.getCount(), deliverable.getCount() - amount);
            final int left = InventoryUtils.transferItemStackToBuilding(building, given, offered);
            stack.shrink(offered - left);
            amount += offered - left;
            if (left > 0)
            {
                break;
            }
        }
        inventory.setChanged();
        return given.isEmpty() ? Result.NO_ITEMS : finish(building, request, given, amount);
    }

    /**
     * The requests nobody in the colony can take care of, so that they wait for a player.
     *
     * @param colony the colony.
     * @return their tokens.
     */
    public static Collection<IToken<?>> waitingRequests(@NotNull final IColony colony)
    {
        final Set<IToken<?>> tokens = new LinkedHashSet<>(colony.getRequestManager().getPlayerResolver().getAllAssignedRequests());
        tokens.addAll(colony.getRequestManager().getRetryingRequestResolver().getAllAssignedRequests());
        return tokens;
    }
}
