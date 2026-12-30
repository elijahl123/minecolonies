package com.minecolonies.core.entity.ai.workers;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blockentities.interfaces.IBlueprintDataProviderBE;
import com.ldtteam.structurize.placement.BlockPlacementResult;
import com.ldtteam.structurize.placement.StructurePhasePlacementResult;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.util.BlockUtils;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.colony.workorders.IWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.api.eventbus.events.colony.buildings.BuildingConstructionModEvent;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.api.util.*;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.buildings.AbstractBuildingStructureBuilder;
import com.minecolonies.core.colony.buildings.modules.settings.BuilderModeSetting;
import com.minecolonies.core.colony.buildings.utils.BuildingBuilderResource;
import com.minecolonies.core.colony.eventhooks.buildingEvents.BuildingBuiltEvent;
import com.minecolonies.core.colony.eventhooks.buildingEvents.BuildingDeconstructedEvent;
import com.minecolonies.core.colony.eventhooks.buildingEvents.BuildingRepairedEvent;
import com.minecolonies.core.colony.eventhooks.buildingEvents.BuildingUpgradedEvent;
import com.minecolonies.core.colony.jobs.AbstractJobStructure;
import com.minecolonies.core.colony.workorders.WorkOrderBuilding;
import com.minecolonies.core.colony.workorders.WorkOrderMiner;
import com.minecolonies.core.entity.ai.workers.util.BlueprintFrameIterator;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import com.minecolonies.core.entity.ai.workers.util.WorkerLoadOnlyStructureHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

import static com.ldtteam.structurize.placement.AbstractBlueprintIterator.NULL_POS;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.IDLE;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.LOAD_STRUCTURE;
import static com.minecolonies.api.util.constant.Constants.STACKSIZE;
import static com.minecolonies.api.util.constant.StatisticsConstants.*;
import static com.minecolonies.api.util.constant.TranslationConstants.COM_MINECOLONIES_COREMOD_ENTITY_BUILDER_BUILD_START;

/**
 * AI class for the builder. Manages building and repairing buildings.
 */
public abstract class AbstractEntityAIStructureWithWorkOrder<J extends AbstractJobStructure<?, J>, B extends AbstractBuildingStructureBuilder>
  extends AbstractEntityAIStructure<J, B>
{
    /**
     * Possible request stages
     */
    protected enum RequestStage
    {
        SOLID_FRAME,
        SOLID,
        WEAK_SOLID,
        DECO,
        ENTITIES
    }

    /**
     * The current request state (0 is solid
     */
    protected RequestStage requestState = RequestStage.SOLID_FRAME;

    /**
     * Request progress pos.
     */
    protected BlockPos requestProgress = null;

    /**
     * Variable telling us if we already recalculated the list.
     * We don't want to persist this anywhere on purpose.
     */
    private boolean recalculated = false;

    /**
     * Frame iterator for requesting.
     */
    private BlueprintFrameIterator requestFrameIterator = null;

    /**
     * The positions whose materials are listed with the frame already.
     */
    private final Set<BlockPos> requestedFrame = new HashSet<>();

    /**
     * In huts where several builders work together: whether the materials for our part are listed. Otherwise the flag of the work order counts.
     */
    private boolean materialsRequested = false;

    /**
     * The id of the work order whose structure is loaded.
     */
    private int loadedOrder = 0;

    /**
     * The split of the structure we work with, see {@link IBuilderWorkOrder#getSplitVersion()}.
     */
    private int splitVersion = 0;

    /**
     * Set when the split changed and our materials have to be listed again.
     */
    private boolean splitChanged = false;

    /**
     * Initialize the builder and add all his tasks.
     *
     * @param job the job he has.
     */
    public AbstractEntityAIStructureWithWorkOrder(@NotNull final J job)
    {
        super(job);
        worker.setCanPickUpLoot(true);
    }

    @Override
    public void storeProgressPos(final BlockPos blockPos, final BuildingProgressStage stage)
    {
        building.setProgressPos(blockPos, stage, worker.getCitizenData());
        worker.getCitizenData().setStatusPosition(blockPos.equals(NULL_POS) ? null : structurePlacer.getB().getProgressPosInWorld(blockPos));
    }

    @Override
    public Tuple<BlockPos, BuildingProgressStage> getProgressPos()
    {
        return building.getProgress(worker.getCitizenData());
    }

    /**
     * Takes the existing workorder, loads the structure and tests the worker order if it is valid.
     */
    @Override
    public IAIState loadRequirements()
    {
        if (loadingBlueprint)
        {
            return getState();
        }

        if (building.getWorkOrder() != null && building.getWorkOrder().isBlueprintLoading())
        {
            // Somebody else loads it, e.g. another builder of the same project.
            return getState();
        }

        if (building.getWorkOrder() == null || building.getWorkOrder().getBlueprint() == null || structurePlacer == null)
        {
            loadStructure();
            final IBuilderWorkOrder wo = building.getWorkOrder();
            if (wo == null)
            {
                Log.getLogger().error(
                  String.format("Worker (%d:%d) ERROR - Starting and missing work order",
                    worker.getCitizenColonyHandler().getColonyOrRegister().getID(),
                    worker.getCitizenData().getId()), new Exception());
                building.setWorkOrder(null);
                return IDLE;
            }

            if (wo instanceof WorkOrderBuilding)
            {
                final IBuilding building = job.getColony().getServerBuildingManager().getBuilding(wo.getLocation());
                if (building == null)
                {
                    Log.getLogger().error(
                      String.format("Worker (%d:%d) ERROR - Starting and missing building(%s)",
                        worker.getCitizenColonyHandler().getColonyOrRegister().getID(), worker.getCitizenData().getId(), wo.getLocation()), new Exception());
                    return IDLE;
                }

                sendStartMessage(wo);

                //Don't go through the CLEAR stage for repairs and upgrades
                if (building.getBuildingLevel() > 0)
                {
                    wo.setCleared(true);
                }
            }
            else if (!(wo instanceof WorkOrderMiner))
            {
                sendStartMessage(wo);
            }
            return getState();
        }

        if (areMaterialsRequested())
        {
            return afterStructureLoading();
        }

        //We need to deal with materials
        requestMaterialsState();
        return getState();
    }

    /**
     * Tell the players that a build starts, once for each hut.
     */
    private void sendStartMessage(final IBuilderWorkOrder workOrder)
    {
        if (isFirstOfHut())
        {
            MessageUtils.forCitizen(worker, COM_MINECOLONIES_COREMOD_ENTITY_BUILDER_BUILD_START, workOrder.getDisplayName())
              .sendTo(worker.getCitizenColonyHandler().getColonyOrRegister().getMessagePlayerEntities());
        }
    }

    /**
     * Load the structure into the AI.
     */
    private void loadStructure()
    {
        final IBuilderWorkOrder workOrder = building.getWorkOrder();

        if (workOrder == null)
        {
            return;
        }

        final BlockPos pos = workOrder.getLocation();
        if (workOrder instanceof WorkOrderBuilding && worker.getCitizenColonyHandler().getColonyOrRegister().getServerBuildingManager().getBuilding(pos) == null)
        {
            Log.getLogger().warn("AbstractBuilding does not exist - removing build request");
            worker.getCitizenColonyHandler().getColonyOrRegister().getWorkManager().removeWorkOrder(workOrder);
            return;
        }

        final boolean removal = workOrder.getWorkOrderType() == WorkOrderType.REMOVE;

        loadedOrder = workOrder.getID();
        splitVersion = workOrder.getSplitVersion();
        splitChanged = false;
        building.updateSplit(workOrder);
        resetMaterialList();
        if (isSplit())
        {
            // The stage is the one of the project, our part of it is checked from the start.
            building.setProgressPos(null, null, worker.getCitizenData());
        }

        loadStructure(workOrder, pos, removal);
        workOrder.setCleared(false);
        if (building.getWorkOrder() == workOrder)
        {
            setMaterialsRequested(removal);
        }
    }

    /**
     * Start listing the materials from the beginning the next time.
     */
    private void resetMaterialList()
    {
        requestProgress = null;
        requestState = RequestStage.SOLID_FRAME;
        requestFrameIterator = null;
    }

    /**
     * Whether the materials for our part of the structure are listed.
     *
     * @return true if so.
     */
    private boolean areMaterialsRequested()
    {
        return building.isBuiltTogether() ? materialsRequested : building.getWorkOrder().isRequested();
    }

    @Override
    protected void setMaterialsRequested(final boolean requested)
    {
        materialsRequested = requested;
        if (isLeading())
        {
            super.setMaterialsRequested(requested);
        }
    }

    /**
     * A builder joined or left the project: our part is a different one now. Drops the old materials list and its requests, and goes through the
     * current stage again. Finished blocks are skipped.
     */
    private void onSplitChanged()
    {
        final IBuilderWorkOrder workOrder = building.getWorkOrder();
        splitVersion = workOrder.getSplitVersion();
        splitChanged = true;

        building.cancelAllRequestsOfCitizenOrBuilding(worker.getCitizenData());
        building.updateSplit(workOrder);
        building.setProgressPos(null, null, worker.getCitizenData());
        worker.getCitizenData().setStatusPosition(null);

        resetSharedProgress();
        listMaterialsAgain();
        if (workOrder.getStage() != null)
        {
            structurePlacer.getB().setStage(workOrder.getStage());
        }
    }

    @Override
    protected void onPartChanged()
    {
        // The requests stay: what is on its way is for our hut, and mostly still needed.
        splitChanged = true;
        listMaterialsAgain();
    }

    /**
     * Throw the list of materials away and make a new one with the next steps.
     */
    private void listMaterialsAgain()
    {
        resetMaterialList();
        recalculated = false;
        setMaterialsRequested(building.getWorkOrder().getWorkOrderType() == WorkOrderType.REMOVE);
    }

    @Override
    @NotNull
    protected IAIState startBuilding()
    {
        if (splitChanged && building.getWorkOrder() != null)
        {
            if (!areMaterialsRequested())
            {
                return LOAD_STRUCTURE;
            }
            splitChanged = false;
        }
        return super.startBuilding();
    }

    /**
     * State for material requesting.
     */
    private void requestMaterialsState()
    {
        if (Constants.BUILDER_INF_RESOURECES || areMaterialsRequested() || building.getWorkOrder().getWorkOrderType() == WorkOrderType.REMOVE)
        {
            recalculated = true;
            return;
        }

        final AbstractBuildingStructureBuilder buildingWorker = building;
        if (requestMaterials())
        {
            setMaterialsRequested(true);
        }
        int newQuantity = buildingWorker.getNeededResources(worker.getCitizenData()).values().stream().mapToInt(ItemStorage::getAmount).sum();
        if (building.getResourceTotal(worker.getCitizenData()) == 0 || newQuantity > building.getResourceTotal(worker.getCitizenData()))
        {
            building.setResourceTotal(newQuantity, worker.getCitizenData());
        }
    }
    @Override
    protected boolean checkIfNeedsItem()
    {
        if (building.hasWorkOrder() && building.getNeededResources(worker.getCitizenData()).isEmpty() && !building.hasCitizenCompletedRequests(worker.getCitizenData()) && !recalculated && (structurePlacer == null || !structurePlacer.getB().hasBluePrint() || !areMaterialsRequested()))
        {
            return false;
        }
        return super.checkIfNeedsItem();
    }

    @Override
    public boolean requestMaterials()
    {
        StructurePhasePlacementResult result;
        final WorkerLoadOnlyStructureHandler<J, B> structure = new WorkerLoadOnlyStructureHandler<>(world,
          structurePlacer.getB().getCenterPos(),
          structurePlacer.getB().getBluePrint(),
          RotationMirror.NONE,
          this);

        if (building.getWorkOrder().getIteratorType().isEmpty())
        {
            final String mode = BuilderModeSetting.getActualValue(building);
            building.getWorkOrder().setIteratorType(mode);
        }

        final StructurePlacer placer = new StructurePlacer(structure, building.getWorkOrder().getIteratorType());

        IBuilding colonyBuilding = worker.getCitizenColonyHandler().getColonyOrRegister().getServerBuildingManager().getBuilding(structurePlacer.getB().getCenterPos());


        if (requestProgress == null)
        {
            final AbstractBuildingStructureBuilder buildingWorker = building;
            buildingWorker.resetNeededResources(worker.getCitizenData());
            requestProgress = NULL_POS;
            requestState = RequestStage.SOLID_FRAME;
            requestedFrame.clear();
        }

        final RequestStage currState = requestState;
        switch (currState)
        {
            case SOLID_FRAME:
                if (colonyBuilding != null && colonyBuilding.getBuildingLevel() > 1)
                {
                    requestState = RequestStage.SOLID;
                    return false;
                }
                if (requestFrameIterator == null)
                {
                    requestFrameIterator = createFrameIteratorForBlueprint(structurePlacer.getB().getBluePrint());
                    if (requestFrameIterator == null)
                    {
                        requestState = RequestStage.SOLID;
                        return false;
                    }
                    requestedFrame.addAll(requestFrameIterator.frameList);
                }

                result = placer.executeStructureStep(world,
                    null,
                    requestProgress,
                    StructurePlacer.Operation.GET_RES_REQUIREMENTS,
                    () -> requestFrameIterator.increment(this::skipBuilding),
                    false, requestFrameIterator);
                break;
            case SOLID:
                result = placer.executeStructureStep(world,
                  null,
                  requestProgress,
                  StructurePlacer.Operation.GET_RES_REQUIREMENTS,
                    () -> placer.getIterator()
                            .increment((info, pos, handler) -> requestedFrame.contains(info.getPos()) || skipBuilding(info, pos, handler)), false);
                break;
            case WEAK_SOLID:
                result = placer.executeStructureStep(world,
                  null,
                  requestProgress,
                  StructurePlacer.Operation.GET_RES_REQUIREMENTS,
                  () -> placer.getIterator().increment(DONT_TOUCH_PREDICATE.or((info, pos, handler) -> !BlockUtils.isWeakSolidBlock(info.getBlockInfo().getState()))),
                  false);
                break;
            case DECO:
                result = placer.executeStructureStep(world,
                  null,
                  requestProgress,
                  StructurePlacer.Operation.GET_RES_REQUIREMENTS,
                  () -> placer.getIterator()
                          .increment(DONT_TOUCH_PREDICATE.or((info, pos, handler) -> BlockUtils.isAnySolid(info.getBlockInfo().getState()) && !isDecoItem(info.getBlockInfo()
                                                                                                                                                            .getState()
                                                                                                                                                            .getBlock()))),
                  false);
                break;
            case ENTITIES:
                result = placer.executeStructureStep(world, null, requestProgress, StructurePlacer.Operation.GET_RES_REQUIREMENTS,
                  () -> placer.getIterator().increment(DONT_TOUCH_PREDICATE.or((info, pos, handler) -> info.getEntities().length == 0)), true);
                break;
            default:
                recalculated = true;
                return true;
        }

        requestProgress = result.getIteratorPos();

        for (final ItemStack stack : result.getBlockResult().getRequiredItems())
        {
            building.addNeededResource(stack, stack.getCount(), worker.getCitizenData());
        }

        if (result.getBlockResult().getResult() == BlockPlacementResult.Result.FINISHED)
        {
            requestProgress = NULL_POS;
            if (requestState == RequestStage.ENTITIES)
            {
                requestState = RequestStage.SOLID_FRAME;
                requestProgress = null;
                recalculated = true;
                requestFrameIterator = null;
                return true;
            }
            requestState = RequestStage.values()[requestState.ordinal() + 1];
        }
        return false;
    }

    @Override
    public void registerBlockAsNeeded(final ItemStack stack)
    {
        final int hashCode = stack.getComponentsPatch().hashCode();
        if (building.getNeededResources(worker.getCitizenData()).get(stack.getItem().getDescriptionId() + "-" + hashCode) == null)
        {
            building.addNeededResource(stack, 1, worker.getCitizenData());
        }
    }

    @Override
    public int getTotalRequiredAmount(final ItemStack deliveredItemStack)
    {
        if (ItemStackUtils.isEmpty(deliveredItemStack))
        {
            return 0;
        }
        final int hashCode = deliveredItemStack.getComponentsPatch().hashCode();
        final BuildingBuilderResource resource = building.getNeededResources(worker.getCitizenData()).get(deliveredItemStack.getItem().getDescriptionId() + "-" + hashCode);
        if (resource != null)
        {
            return resource.getAmount();
        }

        return super.getTotalRequiredAmount(deliveredItemStack);
    }

    @Override
    public void executeSpecificCompleteActions()
    {
        if (building.getWorkOrder().getBlueprint() == null && building.hasWorkOrder())
        {
            //fix for bad structures
            building.complete(worker.getCitizenData());
        }

        if (building.getWorkOrder().getBlueprint() == null)
        {
            return;
        }

        final IWorkOrder wo = building.getWorkOrder();

        if (wo == null)
        {
            Log.getLogger().error(String.format("Worker (%d:%d) ERROR - Finished, but missing work order",
              worker.getCitizenColonyHandler().getColonyOrRegister().getID(),
              worker.getCitizenData().getId()));
        }
        else
        {
            // TODO: Preferably want to use the display name of the building (in order to respect custom name) however this will require an event rework so it stores text components rather than strings
            String workOrderName = wo.getTranslationKey();
            sendCompletionMessage(wo);
            final IColony colony = job.getColony();
            switch (wo.getWorkOrderType())
            {
                case BUILD:
                    StatsUtil.trackStat(worker.getCitizenData().getWorkBuilding(), BUILD_BUILT, 1);
                    colony.getEventDescriptionManager().addEventDescription(new BuildingBuiltEvent(wo.getLocation(), workOrderName));
                    worker.getCitizenColonyHandler().getColonyOrRegister().getStatisticsManager().increment(BUILD_BUILT, colony.getDay());
                    break;
                case UPGRADE:
                    StatsUtil.trackStat(worker.getCitizenData().getWorkBuilding(), BUILD_UPGRADED, 1);
                    colony.getEventDescriptionManager().addEventDescription(new BuildingUpgradedEvent(wo.getLocation(), workOrderName, wo.getTargetLevel()));
                    worker.getCitizenColonyHandler().getColonyOrRegister().getStatisticsManager().increment(BUILD_UPGRADED, colony.getDay());
                    break;
                case REPAIR:
                    StatsUtil.trackStat(worker.getCitizenData().getWorkBuilding(), BUILD_REPAIRED, 1);
                    colony.getEventDescriptionManager().addEventDescription(new BuildingRepairedEvent(wo.getLocation(), workOrderName, wo.getCurrentLevel()));
                    worker.getCitizenColonyHandler().getColonyOrRegister().getStatisticsManager().increment(BUILD_REPAIRED, colony.getDay());
                    break;
                case REMOVE:
                    StatsUtil.trackStat(worker.getCitizenData().getWorkBuilding(), BUILD_REMOVED, 1);
                    colony.getEventDescriptionManager().addEventDescription(new BuildingDeconstructedEvent(wo.getLocation(), workOrderName, wo.getCurrentLevel()));
                    worker.getCitizenColonyHandler().getColonyOrRegister().getStatisticsManager().increment(BUILD_REMOVED, colony.getDay());
                    break;
            }

            building.complete(worker.getCitizenData());

            if (wo instanceof WorkOrderBuilding workOrderBuilding)
            {
                final IBuilding building = colony.getServerBuildingManager().getBuilding(wo.getLocation());
                if (building == null)
                {
                    Log.getLogger().error(String.format("Builder (%d:%d) ERROR - Finished, but missing building(%s)",
                      worker.getCitizenColonyHandler().getColonyOrRegister().getID(),
                      worker.getCitizenData().getId(),
                      wo.getLocation()));
                }
                else
                {
                    switch (wo.getWorkOrderType())
                    {
                        case BUILD:
                        case UPGRADE:
                        case REPAIR:
                            // Normally levels are done through the schematic data, but in case it is missing we do it manually here.
                            final BlockEntity te = worker.level().getBlockEntity(building.getID());
                            if (te instanceof AbstractTileEntityColonyBuilding && ((IBlueprintDataProviderBE) te).getSchematicName().isEmpty())
                            {
                                building.onUpgradeComplete(wo.getBlueprint(), wo.getTargetLevel());
                                building.setBuildingLevel(wo.getTargetLevel());
                            }
                            break;
                        case REMOVE:
                            building.setDeconstructed();
                            break;
                    }
                    IMinecoloniesAPI.getInstance().getEventBus().post(new BuildingConstructionModEvent(building, workOrderBuilding));
                }
            }
        }
        building.resetNeededResources();
    }

    /**
     * Send a completion message to the colony if necessary.
     *
     * @param wo the completed workorder.
     */
    protected void sendCompletionMessage(final IWorkOrder wo)
    {
        //noop
    }

    @Override
    public void reduceNeededResources(final ItemStack stack)
    {
        building.reduceNeededResource(stack, 1, worker.getCitizenData());
    }

    @Override
    protected int getAmountToDump(final IBuilding buildingWorker, final ItemStack stack)
    {
        return building.buildingRequiresCertainAmountOfItem(stack, alreadyKept, true, job.getJobRegistryEntry(), worker.getCitizenData());
    }

    @Override
    protected boolean checkIfCanceled()
    {
        final IBuilderWorkOrder order = building.isBuiltTogether() ? building.getWorkOrder() : null;
        if (order != null)
        {
            order.updateWorkers(building.getColony());
            if (!order.getWorkers().contains(worker.getCitizenData().getId()))
            {
                // Too sick to work: the others go on without us.
                return true;
            }
            if (structurePlacer != null && !loadingBlueprint && order.getID() != loadedOrder)
            {
                // Another builder of the hut finished the last structure, and the hut has a new one already.
                resetCurrentStructure();
                building.cancelAllRequestsOfCitizenOrBuilding(worker.getCitizenData());
                return true;
            }
        }

        if ((building.getWorkOrder() == null && structurePlacer != null) || (structurePlacer != null && !structurePlacer.getB().hasBluePrint()))
        {
            if (building.hasWorkOrder())
            {
                building.getWorkOrder().clearBlueprint();
                building.getColony().getWorkManager().removeWorkOrder(building.getWorkOrder());
            }
            building.setWorkOrder(null);
            resetCurrentStructure();
            building.cancelAllRequestsOfCitizenOrBuilding(worker.getCitizenData());
            building.cancelAllRequestsOfCitizenOrBuilding(null);
            building.setProgressPos(null, BuildingProgressStage.CLEAR, worker.getCitizenData());
            return true;
        }
        if (structurePlacer != null && !loadingBlueprint && building.getWorkOrder().getSplitVersion() != splitVersion)
        {
            onSplitChanged();
            return true;
        }
        return building.getWorkOrder() != null && (!WorldUtil.isBlockLoaded(world, building.getWorkOrder().getLocation()));
    }

    @Override
    protected boolean isAlreadyCleared()
    {
        return building.getWorkOrder() != null && building.getWorkOrder().isCleared();
    }

    /**
     * Check how much of a certain stuck is actually required.
     *
     * @param stack the stack to check.
     * @return the new stack with the correct amount.
     */
    @Override
    @Nullable
    public ItemStack getTotalAmount(@Nullable final ItemStack stack)
    {
        if (ItemStackUtils.isEmpty(stack))
        {
            return null;
        }
        final int hashCode = stack.getComponentsPatch().hashCode();
        final AbstractBuildingStructureBuilder buildingWorker = building;
        BuildingBuilderResource resource = buildingWorker.getNeededResources().get(stack.getItem().getDescriptionId() + "-" + hashCode);

        if (resource == null)
        {
            requestMaterials();
            resource = buildingWorker.getNeededResources().get(stack.getItem().getDescriptionId() + "-" + hashCode);
        }

        if (resource == null)
        {
            return stack;
        }


        final ItemStack resStack = resource.getItemStack().copy();
        resStack.setCount(Math.min(STACKSIZE, resource.getAmount()));
        return resStack;
    }

    @Override
    public void handleSpecificCancelActions()
    {
        building.getColony().getWorkManager().removeWorkOrder(building.getWorkOrder());
        building.setWorkOrder(null);
    }
}
