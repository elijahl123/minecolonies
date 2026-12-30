package com.minecolonies.core.entity.ai.workers;

import com.ldtteam.structurize.blocks.schematic.BlockFluidSubstitution;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.blueprints.v1.BlueprintTagUtils;
import com.ldtteam.structurize.placement.AbstractBlueprintIterator;
import com.ldtteam.structurize.placement.BlockPlacementResult;
import com.ldtteam.structurize.placement.StructurePhasePlacementResult;
import com.ldtteam.structurize.placement.StructurePlacer;
import com.ldtteam.structurize.placement.structure.IStructureHandler;
import com.ldtteam.structurize.placement.handlers.placement.IPlacementHandler;
import com.ldtteam.structurize.util.BlockInfo;
import com.ldtteam.structurize.util.BlockUtils;
import com.ldtteam.structurize.util.BlueprintPositionInfo;
import com.minecolonies.api.blocks.AbstractBlockHut;
import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.crafting.ItemStorage;
import com.minecolonies.api.entity.ai.statemachine.AIEventTarget;
import com.minecolonies.api.entity.ai.statemachine.AITarget;
import com.minecolonies.api.entity.ai.statemachine.states.AIBlockingEventType;
import com.minecolonies.api.entity.ai.statemachine.states.IAIState;
import com.minecolonies.api.entity.ai.workers.util.IBuilderUndestroyable;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.items.ModTags;
import com.minecolonies.api.util.*;
import com.minecolonies.api.util.constant.TagConstants;
import com.minecolonies.core.colony.buildings.AbstractBuildingStructureBuilder;
import com.minecolonies.core.colony.buildings.modules.BuildingResourcesModule;
import com.minecolonies.core.colony.buildings.utils.BuilderBucket;
import com.minecolonies.core.colony.buildings.utils.BuildingBuilderResource;
import com.minecolonies.core.colony.jobs.AbstractJobStructure;
import com.minecolonies.core.entity.ai.workers.util.BlueprintFrameIterator;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import com.minecolonies.core.entity.ai.workers.util.BuildingStructureHandler;
import com.minecolonies.core.tileentities.TileEntityDecorationController;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.ldtteam.shim.neoforge.common.util.TriPredicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.ldtteam.structurize.placement.AbstractBlueprintIterator.NULL_POS;
import static com.minecolonies.api.entity.ai.statemachine.states.AIWorkerState.*;
import static com.minecolonies.api.research.util.ResearchConstants.BLOCK_PLACE_SPEED;
import static com.minecolonies.api.util.constant.CitizenConstants.*;
import static com.minecolonies.api.util.constant.Constants.TICKS_SECOND;
import static com.minecolonies.api.util.constant.SchematicTagConstants.TAG_H_FRAME;
import static com.minecolonies.api.util.constant.SchematicTagConstants.TAG_V_FRAME;
import static com.minecolonies.core.colony.buildings.workerbuildings.BuildingMiner.FILL_BLOCK;
import static com.minecolonies.core.entity.ai.workers.AbstractEntityAIStructure.ItemCheckResult.*;
import static com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage.*;

/**
 * This base ai class is used by ai's who need to build entire structures. These structures have to be supplied as schematics files.
 * <p>
 * Once an ai starts building a structure, control over it is only given back once that is done.
 * <p>
 * If the ai resets, the structure is gone, so just restart building and no progress will be reset.
 *
 * @param <J> the job type this AI has to do.
 */
public abstract class AbstractEntityAIStructure<J extends AbstractJobStructure<?, J>, B extends AbstractBuildingStructureBuilder> extends AbstractEntityAIInteract<J, B>
{
    /**
     * Building block delay
     */
    protected static final int BUILD_BLOCK_DELAY = 15;

    /**
     * The current structure task to be build.
     */
    protected Tuple<StructurePlacer, BuildingStructureHandler<J, B>> structurePlacer;

    /**
     * If the structure state is currently reached limit rather than block placement.
     */
    protected boolean limitReached = false;

    /**
     * We're waiting for the blueprint to finish loading.
     */
    protected boolean loadingBlueprint = false;

    /**
     * Blueprint frame iterator
     */
    private BlueprintFrameIterator frameIterator = null;

    /**
     * How long to wait before looking again for work of other builders to take over, in ticks.
     */
    private static final int TAKE_OVER_INTERVAL = 200;

    /**
     * How often a builder takes over work of others in one structure. Enough to share what is left again and again, but it has to end if some blocks
     * can't be placed.
     */
    private static final int MAX_TAKE_OVERS = 6;

    /**
     * If several builders share the structure: whether we went through our part in the current stage.
     */
    private boolean stagePassed = false;

    /**
     * If several builders share the structure: the first stage in which we left out blocks next to an unfinished part of another builder, or -1.
     */
    private int deferredStage = -1;

    /**
     * When we may look for work of other builders again, and how often we took some over.
     */
    private long nextTakeOver = 0;
    private int  takeOvers    = 0;

    /**
     * Different item check result possibilities.
     */
    public enum ItemCheckResult
    {
        FAIL,
        SUCCESS,
        RECALC
    }

    /**
     * Predicate defining things we don't want the builders to ever touch.
     */
    protected TriPredicate<BlueprintPositionInfo, BlockPos, IStructureHandler> DONT_TOUCH_PREDICATE = (info, worldPos, handler) ->
    {
        final BlockState worldState = handler.getWorld().getBlockState(worldPos);

        return isOtherBuildersPart(info.getPos())
                 || worldState.getBlock() instanceof IBuilderUndestroyable
                 || worldState.getBlock() == Blocks.BEDROCK
                 || (info.getBlockInfo().getState().getBlock() instanceof AbstractBlockHut && handler.getCenterPos().equals(worldPos)
                       && worldState.getBlock() instanceof AbstractBlockHut);
    };

    /**
     * Position where the Builders constructs from.
     */
    protected BlockPos workFrom;

    /**
     * Previous Position where the Builders constructed from.
     */
    protected BlockPos prevBlockPosition;

    /**
     * Block to mine.
     */
    protected BlockPos blockToMine;

    /**
     * Block to go to when building
     */
    protected BlockPos gotoPos = null;

    /**
     * The id in the list of the last picked up item.
     */
    private int pickUpCount = 0;

    /**
     * Creates this ai base class and set's up important things.
     * <p>
     * Always use this constructor!
     *
     * @param job the job class of the ai using this base class.
     */
    protected AbstractEntityAIStructure(@NotNull final J job)
    {
        super(job);
        this.registerTargets(
          /*
           * Check if tasks should be executed.
           */
          new AIEventTarget(AIBlockingEventType.STATE_BLOCKING, this::checkIfCanceled, IDLE, 1),
          /*
           * Select the appropriate State to do next.
           */
          new AITarget(LOAD_STRUCTURE, this::loadRequirements, 5),
          /*
           * Select the appropriate State to do next.
           */
          new AITarget(START_BUILDING, this::startBuilding, 1),
          /*
           * Select the appropriate State to do next.
           */
          new AITarget(MINE_BLOCK, this::doMining, 10),
          /*
           * Check if we have to build something.
           */
          new AITarget(IDLE, START_WORKING, 10),
          /*
           * Start working at the building.
           */
          new AITarget(START_WORKING, this::startWorkingAtOwnBuilding, TICKS_SECOND),
          /*
           * Build the structure and foundation of the building.
           */
          new AITarget(BUILDING_STEP, this::structureStep, STANDARD_DELAY),
          /*
           * Finalize the building and give back control to the ai.
           */
          new AITarget(COMPLETE_BUILD, this::completeBuild, STANDARD_DELAY),
          new AITarget(PICK_UP, this::pickUpMaterial, 5)
        );
    }

    /**
     * Start working at own building. Override for worker specific implementations.
     * @return next state.
     */
    protected IAIState startWorkingAtOwnBuilding()
    {
        if (isThereAStructureToBuild())
        {
            return START_BUILDING;
        }
        return IDLE;
    }

    /**
     * State to pick up material before going back to work.
     *
     * @return the next state to go to.
     */
    public IAIState pickUpMaterial()
    {
        if (structurePlacer == null || !structurePlacer.getB().hasBluePrint())
        {
            return IDLE;
        }

        if (structurePlacer.getB().getStage() == null || structurePlacer.getB().getStage() == BuildingProgressStage.CLEAR)
        {
            pickUpCount = 0;
            return START_WORKING;
        }

        final List<Tuple<Predicate<ItemStack>, Integer>> neededItemsList = new ArrayList<>();

        final BuilderBucket neededRessourcesMap = building.getRequiredResources(worker.getCitizenData());
        final BuildingResourcesModule module = building.getFirstModuleOccurance(BuildingResourcesModule.class);
        if (neededRessourcesMap != null)
        {
            for (final Map.Entry<String, Integer> entry : neededRessourcesMap.getResourceMap().entrySet())
            {
                final BuildingBuilderResource res = module.getResourceFromIdentifier(entry.getKey(), worker.getCitizenData());
                if (res != null)
                {
                    int amount = entry.getValue();
                    neededItemsList.add(new Tuple<>(itemstack -> ItemStackUtils.compareItemStacksIgnoreStackSize(res.getItemStack(), itemstack, true, true), amount));
                }
            }
        }

        if (neededItemsList.size() <= pickUpCount || InventoryUtils.openSlotCount(worker.getInventoryCitizen()) <= MIN_OPEN_SLOTS)
        {
            building.checkOrRequestBucket(building.getRequiredResources(worker.getCitizenData()), worker.getCitizenData());
            building.checkOrRequestBucket(building.getNextBucket(worker.getCitizenData()), worker.getCitizenData());
            pickUpCount = 0;
            return START_WORKING;
        }

        needsCurrently = neededItemsList.get(pickUpCount);
        pickUpCount++;

        if (InventoryUtils.hasItemInProvider(building.getTileEntity(), needsCurrently.getA()))
        {
            return GATHERING_REQUIRED_MATERIALS;
        }

        return PICK_UP;
    }

    /**
     * Completition logic.
     *
     * @return the final state after completition.
     */
    protected IAIState completeBuild()
    {
        incrementActionsDoneAndDecSaturation();
        executeSpecificCompleteActions();
        worker.getCitizenExperienceHandler().addExperience(XP_EACH_BUILDING);
        resetCurrentStructure();
        return IDLE;
    }

    /**
     * Start building this StructureIterator.
     * <p>
     * Will determine where to start.
     *
     * @return the new State to start in.
     */
    @NotNull
    protected IAIState startBuilding()
    {
        if (structurePlacer == null || !structurePlacer.getB().hasBluePrint())
        {
            return LOAD_STRUCTURE;
        }
        return BUILDING_STEP;
    }

    /**
     * The next state after structure loading.
     *
     * @return the next state.
     */
    public IAIState afterStructureLoading()
    {
        return START_BUILDING;
    }

    /**
     * Walk to the current construction site.
     * <p>
     * Calculates and caches the position where to walk to.
     *
     * @param currentBlock the current block it is working on.
     * @return true while walking to the site.
     */
    public abstract boolean walkToConstructionSite(final BlockPos currentBlock);

    /**
     * Checks for blocks that need to be treated as deco
     */
    protected static boolean isDecoItem(Block block)
    {
        return block.defaultBlockState().is(ModTags.decorationItems) || block instanceof BlockFluidSubstitution;
    }

    /**
     * The Structure step to execute the actual placement actions etc.
     *
     * @return the next step to go to.
     */
    protected IAIState structureStep()
    {
        if (!isThereAStructureToBuild())
        {
            return IDLE;
        }
        if (structurePlacer.getB().getStage() == null)
        {
            resetCurrentStructure();
            return IDLE;
        }

        if (!worker.getInventoryCitizen().hasSpace())
        {
            return INVENTORY_FULL;
        }

        final IAIState sharedState = checkSharedStage();
        if (sharedState != null)
        {
            return sharedState;
        }

        checkForExtraBuildingActions();

        // some things to do first! then we go to the actual phase!

        //Fill workFrom with the position from where the builder should build.
        //also ensure we are at that position.
        final BlockPos progress = getProgressPos() == null ? NULL_POS : getProgressPos().getA();
        final BlockPos worldPos = getPosToWorkAt();

        if (getProgressPos() != null)
        {
            structurePlacer.getB().setStage(getProgressPos().getB());
        }

        if ((worldPos != null || blockToMine != null) && !limitReached && (blockToMine == null
                                                                             ? !walkToConstructionSite(worldPos)
                                                                             : !walkToConstructionSite(blockToMine)))
        {
            return getState();
        }

        limitReached = false;

        final StructurePhasePlacementResult result;
        final StructurePlacer placer = structurePlacer.getA();
        final BuildingProgressStage currentStage = structurePlacer.getB().getStage();


        switch (currentStage)
        {
            case BUILD_FRAME:
                if (this.frameIterator == null)
                {
                    final BlueprintFrameIterator localFrameIterator = createFrameIteratorForBlueprint(placer.getHandler().getBluePrint());
                    if (localFrameIterator == null)
                    {
                        result = new StructurePhasePlacementResult(BlockPos.ZERO, new BlockPlacementResult(BlockPos.ZERO, BlockPlacementResult.Result.FINISHED));
                        break;
                    }
                    else
                    {
                        this.frameIterator = localFrameIterator;
                    }
                }
                result = placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.BLOCK_PLACEMENT,
                    () -> frameIterator.increment((info, pos, handler) -> skipBuilding(info, pos, handler) || isPairDeferred(info, pos, handler)), false, frameIterator);
                break;
            case BUILD_SOLID:
                //structure
                result = placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.BLOCK_PLACEMENT,
                  () -> placer.getIterator().increment((info, pos, handler) -> skipBuilding(info, pos, handler) || isPairDeferred(info, pos, handler)), false);
                break;
            case WEAK_SOLID:

                // not solid
                result = placer.executeStructureStep(world,
                  null,
                  progress,
                  StructurePlacer.Operation.BLOCK_PLACEMENT,
                  () -> placer.getIterator()
                          .increment(((info, pos, handler) -> !BlockUtils.isWeakSolidBlock(info.getBlockInfo().getState()) || DONT_TOUCH_PREDICATE.test(info, pos, handler)
                                                                || isDeferred(info, pos, handler))),
                  false);
                break;
            case CLEAR_WATER:
                //water, a whole layer at once: whoever comes last does it for all, see maySharedStageStart
                result = isSplit() && !hasWaterToClear()
                           ? new StructurePhasePlacementResult(BlockPos.ZERO, new BlockPlacementResult(BlockPos.ZERO, BlockPlacementResult.Result.FINISHED))
                           : placer.clearWaterStep(world, progress);
                break;
            case CLEAR_NON_SOLIDS:
                // clear air
                result = placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.BLOCK_PLACEMENT,
                  () -> placer.getIterator().decrement((info, pos, handler) ->
                                                         !(info.getBlockInfo().getState().getBlock() instanceof AirBlock)
                                                           || (handler.getWorld().isEmptyBlock(pos))
                                                           || DONT_TOUCH_PREDICATE.test(info, pos, handler)), false);
                break;
            case DECORATE:
                // not solid
                result = placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.BLOCK_PLACEMENT,
                  () -> placer.getIterator().increment((info, pos, handler) -> skipDecorate(info, pos, handler) || isDeferred(info, pos, handler)), false);
                break;
            case SPAWN:
                if (placer.getHandler().getBluePrint().getEntities().length == 0)
                {
                    result = new StructurePhasePlacementResult(BlockPos.ZERO, new BlockPlacementResult(BlockPos.ZERO, BlockPlacementResult.Result.FINISHED));
                }
                else
                {
                    // entities
                    result = placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.SPAWN_ENTITY,
                      () -> placer.getIterator().increment((info, pos, handler) -> info.getEntities().length == 0 || DONT_TOUCH_PREDICATE.test(info, pos, handler)), true);
                }
                break;
            case REMOVE_WATER:
                //water
                placer.getIterator().setRemoving();
                result = placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.WATER_REMOVAL,
                  () -> placer.getIterator().decrement((info, pos, handler) -> info.getBlockInfo().getState().getFluidState().isEmpty() || isOtherBuildersPart(info.getPos())), false);
                break;
            case REMOVE:
                placer.getIterator().setRemoving();
                result = placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.BLOCK_REMOVAL,
                  () -> placer.getIterator().decrement(this::skipRemoval), true);
                break;
            case CLEAR:
            default:
                result =
                  placer.executeStructureStep(world, null, progress, StructurePlacer.Operation.BLOCK_REMOVAL, () -> placer.getIterator().decrement(this::skipClearing), false);
                break;
        }

        if (result.getBlockResult().getResult() == BlockPlacementResult.Result.FAIL)
        {
            Log.getLogger().error("Failed placement at: " + result.getBlockResult().getWorldPos().toShortString());
        }

        final boolean firstIteration = building.getProgress(worker.getCitizenData()) == null;
        if (result.getBlockResult().getResult() == BlockPlacementResult.Result.FINISHED)
        {
            frameIterator = null;
            if (isSplit())
            {
                // See checkSharedStage for what comes next.
                onSharedStagePassed();
                gotoPos = null;
                blockToMine = null;
                this.storeProgressPos(NULL_POS, currentStage);
                if (firstIteration)
                {
                    building.checkOrRequestBucket(building.getRequiredResources(worker.getCitizenData()), worker.getCitizenData());
                }
                return getState();
            }

            building.nextStage();
            if (!goToNextStage(result))
            {
                building.setProgressPos(null, null, worker.getCitizenData());
                worker.getCitizenData().setStatusPosition(null);
                return COMPLETE_BUILD;
            }
            this.storeProgressPos(NULL_POS, structurePlacer.getB().getStage());
            if (currentStage == CLEAR)
            {
                building.checkOrRequestBucket(building.getRequiredResources(worker.getCitizenData()), worker.getCitizenData());
            }
        }
        else if (result.getBlockResult().getResult() == BlockPlacementResult.Result.LIMIT_REACHED)
        {
            this.limitReached = true;
            this.storeProgressPos(result.getIteratorPos(), structurePlacer.getB().getStage());
        }
        else
        {
            if (structurePlacer.getB().getStage() != CLEAR_WATER && !result.getIteratorPos().equals(NULL_POS))
            {
                gotoPos = result.getIteratorPos();
            }
            else
            {
                gotoPos = null;
            }

            this.storeProgressPos(result.getIteratorPos(), structurePlacer.getB().getStage());
        }

        if (firstIteration)
        {
            building.checkOrRequestBucket(building.getRequiredResources(worker.getCitizenData()), worker.getCitizenData());
        }

        if (result.getBlockResult().getResult() == BlockPlacementResult.Result.MISSING_ITEMS)
        {
            if (hasListOfResInInvOrRequest(this, result.getBlockResult().getRequiredItems(), result.getBlockResult().getRequiredItems().size() > 1) == RECALC)
            {
                setMaterialsRequested(false);
                return LOAD_STRUCTURE;
            }
            return NEEDS_ITEM;
        }

        worker.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        worker.queueSound(SoundEvents.BAMBOO.hitSound().orElseThrow().value(), worker.blockPosition(), 10, 0, 0.5f, 0.1f);

        if (result.getBlockResult().getResult() == BlockPlacementResult.Result.BREAK_BLOCK)
        {
            blockToMine = result.getBlockResult().getWorldPos();
            worker.getCitizenData().setStatusPosition(blockToMine);
            return MINE_BLOCK;
        }
        else
        {
            blockToMine = null;
        }

        final double decrease = 1 - worker.getCitizenColonyHandler().getColonyOrRegister().getResearchManager().getResearchEffects().getEffectStrength(BLOCK_PLACE_SPEED);
        setDelay((int) ((BUILD_BLOCK_DELAY * PROGRESS_MULTIPLIER / (getPlaceSpeedLevel() / 2 + PROGRESS_MULTIPLIER)) * decrease));

        return getState();
    }

    /**
     * Whether another builder working on the same structure has to take care of a position.
     *
     * @param localPos the position in the blueprint.
     * @return true if so.
     */
    protected boolean isOtherBuildersPart(final BlockPos localPos)
    {
        return isSplit() && building.getWorkOrder().getWorkerFor(localPos) != worker.getCitizenData().getId();
    }

    /**
     * Whether other builders, of this hut or of another one, work on the same structure.
     *
     * @return true if so.
     */
    public boolean isSplit()
    {
        final IBuilderWorkOrder workOrder = building.getWorkOrder();
        return workOrder != null && building.isBuiltTogether() && workOrder.isSplit();
    }

    /**
     * Whether this builder does the things that can't be split, and finishes the structure.
     *
     * @return true if so, also for a builder who works alone.
     */
    protected boolean isLeading()
    {
        return !isSplit() || building.getWorkOrder().getWorkers().getFirst() == worker.getCitizenData().getId();
    }

    /**
     * Whether this builder is the first one of its hut, who does what is needed only once for each hut.
     *
     * @return true if so, also for a builder who works alone.
     */
    protected boolean isFirstOfHut()
    {
        if (!isSplit())
        {
            return true;
        }
        final List<Integer> workers = building.getWorkOrder().getWorkers();
        return building.getBuilders().stream().map(ICitizenData::getId).filter(workers::contains).findFirst().orElse(0) == worker.getCitizenData().getId();
    }

    /**
     * How many stages another builder of a shared structure has completely finished.
     */
    private int getStagesDone(final int citizenId)
    {
        final IBuilderWorkOrder workOrder = building.getWorkOrder();
        return workOrder.getStagesDone(citizenId, structurePlacer.getB().indexOf(workOrder.getStage()));
    }

    /**
     * Whether all other builders of a shared structure have finished a number of stages.
     */
    private boolean haveOthersDone(final int stages)
    {
        for (final int citizenId : building.getWorkOrder().getWorkers())
        {
            if (citizenId != worker.getCitizenData().getId() && getStagesDone(citizenId) < stages)
            {
                return false;
            }
        }
        return true;
    }

    /**
     * Tell the others how far we are. The project as a whole is at the first stage that somebody still works on.
     */
    private void setOwnStagesDone(final int stages)
    {
        final BuildingStructureHandler<J, B> handler = structurePlacer.getB();
        final IBuilderWorkOrder workOrder = building.getWorkOrder();
        workOrder.setStagesDone(worker.getCitizenData().getId(), stages);

        int first = handler.getStageCount() - 1;
        for (final int citizenId : workOrder.getWorkers())
        {
            first = Math.min(first, getStagesDone(citizenId));
        }
        workOrder.setStage(handler.getStage(first));
    }

    /**
     * Whether a block has to wait because it is next to the part of another builder who is not that far yet: it may need the other one's blocks as
     * support, or reach into a place that is still to be cleared. We come back for it, see {@link #checkSharedStage()}.
     */
    private boolean isDeferred(final BlueprintPositionInfo info, final BlockPos pos, final IStructureHandler handler)
    {
        if (!isSplit())
        {
            return false;
        }

        final BlockPos size = structurePlacer.getA().getIterator().getSize();
        final int stage = structurePlacer.getB().getStageIndex();
        for (final Direction direction : Direction.Plane.HORIZONTAL)
        {
            final BlockPos neighbor = info.getPos().relative(direction);
            if (neighbor.getX() < 0 || neighbor.getZ() < 0 || neighbor.getX() >= size.getX() || neighbor.getZ() >= size.getZ() || !isOtherBuildersPart(neighbor))
            {
                continue;
            }
            if (getStagesDone(building.getWorkOrder().getWorkerFor(neighbor)) < stage
                  && !IPlacementHandler.doesWorldStateMatchBlueprintState(info.getBlockInfo(), pos, handler))
            {
                deferredStage = deferredStage < 0 ? stage : Math.min(deferredStage, stage);
                return true;
            }
        }
        return false;
    }

    /**
     * Same as {@link #isDeferred} for the stages that place what needs no support: only beds, which reach across the border as soon as one half is
     * placed, and blocks like racks that connect to a second one. The rest can be placed at any time.
     */
    private boolean isPairDeferred(final BlueprintPositionInfo info, final BlockPos pos, final IStructureHandler handler)
    {
        final BlockState state = info.getBlockInfo().getState();
        return (state.getBlock() instanceof BedBlock || state.hasBlockEntity()) && isDeferred(info, pos, handler);
    }

    /**
     * Whether another builder took over the place of the block we are about to clear: by now there can be a new wall.
     */
    private boolean isMiningOutdated()
    {
        final BuildingStructureHandler<J, B> handler = structurePlacer.getB();
        final BlockPos localPos = blockToMine.subtract(handler.getCenterPos()).offset(handler.getBluePrint().getPrimaryBlockOffset());
        return isOtherBuildersPart(localPos) || building.getWorkOrder().isPartCleared(localPos);
    }

    /**
     * Whether there is water in the way anywhere in the structure.
     */
    private boolean hasWaterToClear()
    {
        final BuildingStructureHandler<J, B> handler = structurePlacer.getB();
        for (final BlockInfo info : handler.getBluePrint().getBlockInfoAsList())
        {
            final BlockState state = info.getState();
            if (state != null && state.getFluidState().isEmpty()
                  && state.getBlock() != com.ldtteam.structurize.blocks.ModBlocks.blockSubstitution.get()
                  && state.getBlock() != com.ldtteam.structurize.blocks.ModBlocks.blockFluidSubstitution.get()
                  && !world.getFluidState(handler.getProgressPosInWorld(info.getPos())).isEmpty())
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether we can start with a stage while other builders may still be at an earlier one. Most stages only depend on what is below or above, and
     * that is in the own part. Blocks at the border are left out for a while instead, see {@link #isDeferred}.
     */
    private boolean maySharedStageStart(final int stage)
    {
        return switch (structurePlacer.getB().getStage(stage))
        {
            // It would flow back in as long as there are walls missing.
            case CLEAR_WATER -> haveOthersDone(stage) || !hasWaterToClear();
            // Paintings and the like can hang across the border.
            case SPAWN -> haveOthersDone(stage) || structurePlacer.getB().getBluePrint().getEntities().length == 0;
            default -> true;
        };
    }

    /**
     * Called when nothing is left to do for the current stage in the own part of a shared structure, apart from what was left out.
     */
    private void onSharedStagePassed()
    {
        final BuildingStructureHandler<J, B> handler = structurePlacer.getB();
        if (handler.getStage() == CLEAR)
        {
            building.getWorkOrder().setPartCleared(worker.getCitizenData().getId());
        }
        stagePassed = true;
        setOwnStagesDone(deferredStage < 0 ? handler.getStageIndex() + 1 : deferredStage);
    }

    /**
     * Decides what a builder of a shared structure does once it is through with a stage. The builders don't wait for each other wherever possible.
     *
     * @return the state to go to instead of building, or null to go on building.
     */
    @Nullable
    private IAIState checkSharedStage()
    {
        if (!isSplit())
        {
            return null;
        }

        final IBuilderWorkOrder workOrder = building.getWorkOrder();
        final BuildingStructureHandler<J, B> handler = structurePlacer.getB();
        building.advanceToStage(handler.indexOf(workOrder.getStage()));

        if (workOrder.pollPartReduced(worker.getCitizenData().getId()))
        {
            return restartWithNewPart(handler.getStageIndex());
        }

        if (!stagePassed)
        {
            return null;
        }

        if (deferredStage >= 0 && haveOthersDone(deferredStage))
        {
            // The others are far enough for the blocks that we left out.
            final int stage = deferredStage;
            deferredStage = -1;
            startSharedStage(stage);
            return getState();
        }

        final int nextStage = handler.getStageIndex() + 1;
        if (nextStage < handler.getStageCount() && maySharedStageStart(nextStage))
        {
            startSharedStage(nextStage);
            return getState();
        }

        if (nextStage >= handler.getStageCount() && deferredStage < 0 && haveOthersDone(handler.getStageCount()))
        {
            if (!isLeading())
            {
                // The first builder finishes the order, that also releases the others.
                return getState();
            }

            building.nextStage();
            building.setProgressPos(null, null, worker.getCitizenData());
            worker.getCitizenData().setStatusPosition(null);
            return COMPLETE_BUILD;
        }

        if (takeOvers < MAX_TAKE_OVERS && world.getGameTime() >= nextTakeOver)
        {
            nextTakeOver = world.getGameTime() + TAKE_OVER_INTERVAL;
            final int other = workOrder.takeOverWork(worker.getCitizenData().getId(), this::isUnfinished);
            if (other != 0)
            {
                takeOvers++;
                final int stage = Math.min(getStagesDone(other), handler.getStageIndex());
                setOwnStagesDone(Math.min(stage, getStagesDone(worker.getCitizenData().getId())));
                return restartWithNewPart(stage);
            }
        }

        setDelay(TICKS_SECOND);
        return getState();
    }

    /**
     * Whether there is something left to do at a position of a shared structure.
     */
    private boolean isUnfinished(final BlockPos localPos)
    {
        final BuildingStructureHandler<J, B> handler = structurePlacer.getB();
        if (getStagesDone(building.getWorkOrder().getWorkerFor(localPos)) >= handler.getStageCount())
        {
            // Whoever is through can't do more about it.
            return false;
        }

        final BlueprintPositionInfo info = handler.getBluePrint().getBluePrintPositionInfo(localPos, false);
        final BlockPos worldPos = handler.getProgressPosInWorld(localPos);
        if (handler.indexOf(REMOVE) > 0)
        {
            return !isRemoved(info, worldPos, handler);
        }
        return info.getBlockInfo().getState() != null && !IPlacementHandler.doesWorldStateMatchBlueprintState(info.getBlockInfo(), worldPos, handler);
    }

    /**
     * Go on after our part of a shared structure got bigger or smaller: list the materials again and go through the part from a certain stage on.
     *
     * @param stage the index of the stage.
     * @return the next state.
     */
    private IAIState restartWithNewPart(final int stage)
    {
        structurePlacer.getB().setStage(structurePlacer.getB().getStage(stage));
        resetStageProgress();
        // Without a progress the materials get ordered with the next step.
        building.setProgressPos(null, null, worker.getCitizenData());
        onPartChanged();
        return LOAD_STRUCTURE;
    }

    /**
     * Called when our part of a shared structure got bigger or smaller, the materials have to be listed again.
     */
    protected void onPartChanged()
    {
        setMaterialsRequested(false);
    }

    /**
     * Start with the own part of a stage of a shared structure.
     *
     * @param stage the index of the stage.
     */
    private void startSharedStage(final int stage)
    {
        final boolean wasClearing = structurePlacer.getB().getStage() == CLEAR;
        structurePlacer.getB().setStage(structurePlacer.getB().getStage(stage));
        resetStageProgress();
        storeProgressPos(NULL_POS, structurePlacer.getB().getStage());
        if (wasClearing)
        {
            building.checkOrRequestBucket(building.getRequiredResources(worker.getCitizenData()), worker.getCitizenData());
        }
    }

    /**
     * Forget everything about our part of a shared structure, because there is another structure or it is split in another way.
     */
    protected void resetSharedProgress()
    {
        resetStageProgress();
        deferredStage = -1;
        nextTakeOver = 0;
        takeOvers = 0;
    }

    /**
     * Forget where we were within the current stage.
     */
    protected void resetStageProgress()
    {
        stagePassed = false;
        frameIterator = null;
        gotoPos = null;
        blockToMine = null;
        workFrom = null;
        limitReached = false;
    }

    /**
     * Remember whether the materials for the own part of the structure are listed.
     *
     * @param requested true if so.
     */
    protected void setMaterialsRequested(final boolean requested)
    {
        building.getWorkOrder().setRequested(requested);
    }

    /**
     * Queries the frame tags from the blueprint and creates the frame iterator.
     * @param blueprint the blueprint to query it from.
     * @return the iterator to construct the frame.
     */
    protected BlueprintFrameIterator createFrameIteratorForBlueprint(final Blueprint blueprint)
    {
        final Map<BlockPos, List<String>> tags = BlueprintTagUtils.getBlueprintTags(blueprint);
        final BlockPos offset = blueprint.getPrimaryBlockOffset();
        final List<BlockPos> hframePos = new ArrayList<>();
        final List<BlockPos> vframePos = new ArrayList<>();

        for (final Map.Entry<BlockPos, List<String>> tag : tags.entrySet())
        {

            if (tag.getValue().contains(TAG_H_FRAME))
            {
                hframePos.add(tag.getKey().offset(offset));
            }
            if (tag.getValue().contains(TAG_V_FRAME))
            {
                vframePos.add(tag.getKey().offset(offset));
            }
        }

        // Less than 2 h-frames for connection and no v-frames and there is no frame to build.
        if (hframePos.size() < 2 && vframePos.isEmpty())
        {
            return null;
        }

        return new BlueprintFrameIterator(structurePlacer.getB(), hframePos, vframePos);
    }

    /**
     * Get the position the citizen needs to walk to in order to build
     *
     * @return the position to go to
     */
    protected BlockPos getPosToWorkAt()
    {
        if (gotoPos != null)
        {
            return structurePlacer.getB().getProgressPosInWorld(gotoPos);
        }
        else
        {
            return building.getWorkOrder().getLocation();
        }
    }

    /**
     * This method is called when a stage is finished, and it is needed to go to the next stage
     *
     * @return whether it succeeded, i.e. there was a next stage to go to.
     */
    protected boolean goToNextStage(StructurePhasePlacementResult result)
    {
        return structurePlacer.getB().nextStage();
    }

    /**
     * Checks which blocks are skipped on decorate
     *
     * @param info
     * @param pos
     * @param handler
     * @return
     */
    private boolean skipDecorate(final BlueprintPositionInfo info, final BlockPos pos, final IStructureHandler handler)
    {
        final BlockState blockInfoState = info.getBlockInfo().getState();
        return (!isDecoItem(blockInfoState.getBlock()) && BlockUtils.isAnySolid(blockInfoState)) || DONT_TOUCH_PREDICATE.test(info, pos, handler);
    }

    /**
     * Checks wich blocks are skipped on building
     *
     * @param info
     * @param pos
     * @param handler
     * @return
     */
    protected boolean skipBuilding(final BlueprintPositionInfo info, final BlockPos pos, final IStructureHandler handler)
    {
        final BlockState blockInfoState = info.getBlockInfo().getState();
        return !BlockUtils.canBlockFloatInAir(blockInfoState)
                 || isDecoItem(blockInfoState.getBlock())
                 || DONT_TOUCH_PREDICATE.test(info, pos, handler);
    }

    /**
     * Checks which blocks are skipped on clearing
     *
     * @param info
     * @param pos
     * @param handler
     * @return
     */
    protected boolean skipClearing(final BlueprintPositionInfo info, final BlockPos pos, final IStructureHandler handler)
    {
        if (info.getBlockInfo().getState().getBlock() == com.ldtteam.structurize.blocks.ModBlocks.blockFluidSubstitution.get()
              || isOtherBuildersPart(info.getPos())
              || (building.getWorkOrder() != null && building.getWorkOrder().isPartCleared(info.getPos())))
        {
            return true;
        }

        final BlockState state = handler.getWorld().getBlockState(pos);
        return state.getBlock() instanceof IBuilderUndestroyable
                 || state.getBlock() == Blocks.BEDROCK
                 || state.isAir()
                 || !state.getFluidState().isEmpty();
    }

    /**
     * Checks which blocks are skipped on removal on building upgrade
     *
     * @param info
     * @param pos
     * @param handler
     * @return
     */
    private boolean skipRemoval(final BlueprintPositionInfo info, final BlockPos pos, final IStructureHandler handler)
    {
        return isOtherBuildersPart(info.getPos()) || isRemoved(info, pos, handler);
    }

    /**
     * Whether there is nothing to remove at a position.
     */
    private static boolean isRemoved(final BlueprintPositionInfo info, final BlockPos pos, final IStructureHandler handler)
    {
        final BlockState infoBlockState = info.getBlockInfo().getState();
        final Block infoBlock = infoBlockState.getBlock();
        if (infoBlockState.isAir()
              || infoBlock == com.ldtteam.structurize.blocks.ModBlocks.blockSolidSubstitution.get()
              || infoBlock == com.ldtteam.structurize.blocks.ModBlocks.blockSubstitution.get()
              || infoBlock == com.ldtteam.structurize.blocks.ModBlocks.blockFluidSubstitution.get())
        {
            return true;
        }

        final BlockState state = handler.getWorld().getBlockState(pos);
        return state.isAir() || state.getBlock() instanceof IBuilderUndestroyable || state.getBlock() == Blocks.WATER;
    }

    /**
     * Get the level that affects the place speed.
     *
     * @return the level.
     */
    public abstract int getPlaceSpeedLevel();

    @Override
    public IAIState getStateAfterPickUp()
    {
        return PICK_UP;
    }

    @Override
    public IAIState afterRequestPickUp()
    {
        return INVENTORY_FULL;
    }

    @Override
    public IAIState afterDump()
    {
        return PICK_UP;
    }

    /**
     * Separate step for mining.
     *
     * @return the next state to go to.
     */
    public IAIState doMining()
    {
        if (blockToMine == null)
        {
            return BUILDING_STEP;
        }

        if (structurePlacer == null)
        {
            return IDLE;
        }

        if (isSplit() && structurePlacer.getB().getStage() == CLEAR && isMiningOutdated())
        {
            blockToMine = null;
            return BUILDING_STEP;
        }

        final BlockState worldState = world.getBlockState(blockToMine);
        if (worldState.getBlock() instanceof AirBlock || worldState.getBlock() == Blocks.WATER)
        {
            return BUILDING_STEP;
        }

        if (!walkToConstructionSite(blockToMine))
        {
            return getState();
        }

        if (workFrom == null)
        {
            return getState();
        }

        if (!mineBlock(blockToMine, workFrom))
        {
            worker.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            return getState();
        }
        worker.decreaseSaturationForContinuousAction();
        return BUILDING_STEP;
    }

    /**
     * Loads the structure given the name, rotation and position.
     *
     * @param workOrder   the work order.
     * @param position    the position to set it.
     * @param removal     if removal step.
     */
    public void loadStructure(@NotNull final IBuilderWorkOrder workOrder, final BlockPos position, final boolean removal)
    {
        this.loadingBlueprint = true;
        workOrder.loadBlueprint(world, (blueprint -> {
            if (blueprint == null)
            {
                handleSpecificCancelActions();
                Log.getLogger()
                  .warn("Couldn't find structure with name: " + workOrder.getStructurePath() + " in: " + workOrder.getStructurePack() + ". Aborting loading procedure");
                this.loadingBlueprint = false;
                return;
            }

            final BuildingStructureHandler<J, B> structure;
            IBuilding colonyBuilding = worker.getCitizenColonyHandler().getColonyOrRegister().getServerBuildingManager().getBuilding(position);
            final BlockEntity entity = world.getBlockEntity(position);

            if (removal)
            {
                structure = new BuildingStructureHandler<>(world,
                    workOrder,
                    this, new BuildingProgressStage[] {REMOVE_WATER, REMOVE});
                setTotalStages(2);
            }
            else if ((colonyBuilding != null && (colonyBuilding.getBuildingLevel() > 0 || colonyBuilding.hasParent())) ||
                       (entity instanceof TileEntityDecorationController && Utils.getBlueprintLevel(((TileEntityDecorationController) entity).getBlueprintPath()) != -1))
            {
                structure = new BuildingStructureHandler<>(world,
                    workOrder,
                    this, new BuildingProgressStage[] {BUILD_SOLID, WEAK_SOLID, CLEAR_WATER, CLEAR_NON_SOLIDS, DECORATE, SPAWN});
                setTotalStages(5);
            }
            else
            {
                structure = new BuildingStructureHandler<>(world,
                    workOrder,
                    this, new BuildingProgressStage[] {CLEAR, BUILD_FRAME, BUILD_SOLID, WEAK_SOLID, CLEAR_WATER, CLEAR_NON_SOLIDS, DECORATE, SPAWN});
                setTotalStages(6);
            }

            setStructurePlacer(structure);

            if (getProgressPos() != null)
            {
                structure.setStage(getProgressPos().getB());
            }
            this.loadingBlueprint = false;
        }));
    }

    private void setTotalStages(final int total)
    {
        if (isFirstOfHut())
        {
            building.setTotalStages(total);
        }
    }

    /**
     * Set the structure placer.
     *
     * @param structure the placer.
     */
    public void setStructurePlacer(final BuildingStructureHandler<J, B> structure)
    {
        structurePlacer = new Tuple<>(new StructurePlacer(structure), structure);
    }

    /**
     * Check the placers inventory for the items in the itemList and remove it of the list if found.
     *
     * @param placer   the placer.
     * @param itemList the list to check.
     * @param force    if force insertion.
     * @return true if need to request.
     */
    public static <J extends AbstractJobStructure<?, J>, B extends AbstractBuildingStructureBuilder> ItemCheckResult hasListOfResInInvOrRequest(
      @NotNull final AbstractEntityAIStructure<J, B> placer,
      final List<ItemStack> itemList,
      final boolean force)
    {
        final Map<ItemStorage, Integer> requestedMap = new HashMap<>();
        for (final ItemStack stack : itemList)
        {
            if (stack.getItem() instanceof BlockItem && isBlockFree(((BlockItem) stack.getItem()).getBlock().defaultBlockState()))
            {
                continue;
            }

            ItemStorage tempStorage = new ItemStorage(stack.copy());
            if (requestedMap.containsKey(tempStorage))
            {
                final int oldSize = requestedMap.get(tempStorage);
                tempStorage.setAmount(tempStorage.getAmount() + oldSize);
            }
            requestedMap.put(tempStorage, tempStorage.getAmount());
        }

        for (final ItemStorage stack : requestedMap.keySet())
        {
            if (!InventoryUtils.hasItemInItemHandler(placer.getInventory(), stack1 -> ItemStackUtils.compareItemStacksIgnoreStackSize(stack.getItemStack(), stack1))
                  && !placer.building.hasResourceInBucket(stack.getItemStack(), placer.getWorker().getCitizenData()))
            {
                return RECALC;
            }
        }
        // TODO: Why predicate based search when we got our ItemStorages we look for already?
        final List<ItemStack> foundStacks = InventoryUtils.filterItemHandler(placer.getWorker().getInventoryCitizen(),
          itemStack -> requestedMap.keySet().stream().anyMatch(storage -> ItemStackUtils.compareItemStacksIgnoreStackSize(storage.getItemStack(), itemStack)));

        final Map<ItemStorage, Integer> localMap = new HashMap<>();
        for (final ItemStack stack : foundStacks)
        {
            ItemStorage tempStorage = new ItemStorage(stack.copy());
            if (localMap.containsKey(tempStorage))
            {
                final int oldSize = localMap.get(tempStorage);
                tempStorage.setAmount(tempStorage.getAmount() + oldSize);
            }
            localMap.put(tempStorage, tempStorage.getAmount());
        }

        if (force)
        {
            for (final Map.Entry<ItemStorage, Integer> local : localMap.entrySet())
            {
                int req = requestedMap.getOrDefault(local.getKey(), 0);
                if (req != 0)
                {
                    if (local.getValue() >= req)
                    {
                        requestedMap.remove(local.getKey());
                    }
                    else
                    {
                        requestedMap.put(local.getKey(), req - local.getValue());
                    }
                }
            }
        }
        else
        {
            requestedMap.entrySet()
              .removeIf(entry -> ItemStackUtils.isEmpty(entry.getKey().getItemStack()) || foundStacks.stream()
                                                                                            .anyMatch(target -> ItemStackUtils.compareItemStacksIgnoreStackSize(target,
                                                                                              entry.getKey().getItemStack())));
        }

        final ICitizenData citizenData = placer.getWorker().getCitizenData();
        final int citizenId = citizenData.getId();
        for (final Map.Entry<ItemStorage, Integer> placedStack : requestedMap.entrySet())
        {
            final ItemStack stack = placedStack.getKey().getItemStack();
            if (ItemStackUtils.isEmpty(stack))
            {
                return FAIL;
            }

            final List<IRequest<?>> requests = placer.building.getOpenRequestsOfCitizenOrBuilding(citizenId, e -> e.getRequest() instanceof IDeliverable deliverable && deliverable.matches(stack));
            final List<IRequest<?>> completedRequests = placer.building.getCompletedRequestsOfCitizenOrBuilding(citizenData, e -> e.getRequest() instanceof IDeliverable deliverable && deliverable.matches(stack));

            if (requests.isEmpty() && completedRequests.isEmpty())
            {
                final Stack stackRequest = new Stack(stack, placer.getTotalAmount(stack).getCount(), 1);
                placer.getWorker().getCitizenData().createRequest(stackRequest);
                placer.registerBlockAsNeeded(stack);
                return FAIL;
            }
            else
            {
                for (final IRequest<?> request : requests)
                {
                    placer.building.moveToSyncCitizen(citizenData, request);
                }

                for (final IRequest<?> request : completedRequests)
                {
                    placer.building.moveToSyncCitizen(citizenData, request);
                }
            }
            return FAIL;
        }
        return SUCCESS;
    }

    /**
     * Load all requirements of the structure.
     *
     * @return the next state to go to.
     */
    public IAIState loadRequirements()
    {
        return START_WORKING;
    }

    /**
     * Iterates through all the required resources and stores them in the building.
     *
     * @return true if finished.
     */
    public boolean requestMaterials()
    {
        /*
         *  Override if needed.
         */
        return true;
    }

    /**
     * Register the block as needed at the building if possible.
     *
     * @param stack the stack.
     */
    public void registerBlockAsNeeded(final ItemStack stack)
    {
        /*
         * Override in child if possible.
         */
    }

    /**
     * Store the progressPos in the building if possible for the worker.
     *
     * @param blockPos the progressResult.
     * @param stage    the current stage.
     */
    public void storeProgressPos(final BlockPos blockPos, final BuildingProgressStage stage)
    {
        /*
         * Override if needed.
         */
    }

    /**
     * Calculates the working position.
     * <p>
     * Takes a min distance from width and length.
     * <p>
     * Then finds the floor level at that distance and then check if it does contain two air levels.
     *
     * @param targetPosition the position to work at.
     * @return BlockPos position to work from.
     */
    @Override
    public BlockPos getWorkingPosition(final BlockPos targetPosition)
    {
        //get length or width either is larger.
        final int length = structurePlacer.getB().getBluePrint().getSizeX();
        final int width = structurePlacer.getB().getBluePrint().getSizeZ();
        final int distance = Math.max(width, length) + MIN_ADDITIONAL_RANGE_TO_BUILD;

        return getWorkingPosition(distance, targetPosition, 0);
    }

    /**
     * Defines blocks that can be built for free.
     *
     * @param block The block to check if it is free.
     * @return true or false.
     */
    public static boolean isBlockFree(@Nullable final BlockState block)
    {
        return block == null
                 || BlockUtils.isWater(block)
                 || block.is(BlockTags.LEAVES)
                 || block.getBlock() == ModBlocks.blockDecorationPlaceholder;
    }

    /**
     * Let childs overwrite this if necessary.
     *
     * @return true if so.
     */
    protected boolean isAlreadyCleared()
    {
        return false;
    }

    /**
     * Get the current block being placed/removed. May be null if nothing is loaded yet.
     *
     * @return the current building position, or null.
     */
    @Nullable
    public BlockPos getCurrentBuildingPosition()
    {
        if (structurePlacer == null || structurePlacer.getA() == null || structurePlacer.getB() == null)
        {
            return null;
        }

        final BlockPos progressPos = structurePlacer.getA().getIterator().getProgressPos();
        if (progressPos == null || progressPos.equals(NULL_POS))
        {
            return null;
        }

        return structurePlacer.getB().getProgressPosInWorld(progressPos);
    }

    /**
     * Get the current working position for the worker. If workFrom is null calculate a new one.
     *
     * @return the current working position.
     */
    protected BlockPos getCurrentWorkingPosition()
    {
        return workFrom == null ? getWorkingPosition(getCurrentBuildingPosition()) : workFrom;
    }

    /**
     * Check if there is a StructureIterator to be build.
     *
     * @return true if we should start building.
     */
    protected boolean isThereAStructureToBuild()
    {
        if (structurePlacer == null || !structurePlacer.getB().hasBluePrint() || building.getWorkOrder() == null)
        {
            return false;
        }
        return true;
    }

    /**
     * Reduces the needed resources by 1.
     *
     * @param stack the stack which has been used now.
     */
    public void reduceNeededResources(final ItemStack stack)
    {
        /*
         * Nothing to be done here. Workers overwrite this if necessary.
         */
    }

    /**
     * Check for extra building options to do with each block.
     */
    public void checkForExtraBuildingActions()
    {
        /*
         * Override by worker if necessary.
         */
    }

    /**
     * Specific actions to handle a cancellation of a structure.
     */
    public void handleSpecificCancelActions()
    {
        /*
         * Child classes have to override this.
         */
    }

    /**
     * Check how much of a certain stuck is actually required.
     *
     * @param stack the stack to check.
     * @return the new stack with the correct amount.
     */
    @Nullable
    public ItemStack getTotalAmount(@Nullable final ItemStack stack)
    {
        return stack;
    }

    /**
     * Set the currentStructure to null.
     */
    public void resetCurrentStructure()
    {
        workFrom = null;
        stagePassed = false;
        deferredStage = -1;
        takeOvers = 0;
        structurePlacer = null;
        building.setProgressPos(null, null, worker.getCitizenData());
        worker.getCitizenData().setStatusPosition(null);
        frameIterator = null;
    }

    /**
     * Get the worker of the AI.
     *
     * @return the EntityCitizen object.
     */
    public AbstractEntityCitizen getWorker()
    {
        return this.worker;
    }

    /**
     * Get the current structure progress,
     *
     * @return the progress with the current stage.
     */
    public abstract Tuple<BlockPos, BuildingProgressStage> getProgressPos();

    /**
     * Check if a solid substitution block should be overwritten in a specific case.
     *
     * @param worldBlock    the worldblock.
     * @param worldMetadata the world metadata.
     * @return true if should be overwritten.
     */
    public abstract boolean shallReplaceSolidSubstitutionBlock(final Block worldBlock, final BlockState worldMetadata);

    /**
     * Searches a handy block to substitute a non-solid space which should be guaranteed solid.
     *
     * @param ignored the location the block should be at.
     * @param virtualBlocks blueprint blocks, fnc may return null if virtual block is not available (then use level instead for getting surrounding block states), pos argument is using world coords
     * @return the Block.
     */
    public BlockState getSolidSubstitution(final BlockPos ignored, final Function<BlockPos, @Nullable BlockState> virtualBlocks)
    {
        return building.getSetting(FILL_BLOCK).getValue().getBlock().defaultBlockState();
    }

    /**
     * Execute specific actions on loading a structure.
     */
    protected abstract void executeSpecificCompleteActions();

    /**
     * Check if the structure tusk has been canceled.
     *
     * @return true if reset to idle.
     */
    protected abstract boolean checkIfCanceled();
}
