package com.minecolonies.api.colony.workorders;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public interface IBuilderWorkOrder extends IServerWorkOrder
{
    /**
     * Get the amount of resources this work order still requires.
     *
     * @return the amount of resources.
     */
    int getAmountOfResources();

    /**
     * Set the amount of resources this work order still requires.
     *
     * @param newQuantity the new amount of resources.
     */
    void setAmountOfResources(int newQuantity);

    /**
     * Get the iterator type (method of construction) of the work order.
     *
     * @return the iterator type.
     */
    String getIteratorType();

    /**
     * Set the iterator type (method of construction) of the work order.
     *
     * @param iteratorType the new iterator type.
     */
    void setIteratorType(String iteratorType);

    /**
     * Whether the area of the work order has been cleared out or not.
     *
     * @return true if the area is cleared.
     */
    boolean isCleared();

    /**
     * Set whether the area of the work order has been cleared out or not.
     *
     * @param cleared the new cleared state.
     */
    void setCleared(boolean cleared);

    /**
     * Set whether the building has been cleared.
     *
     * @param requested true if the building has been cleared.
     */
    void setRequested(boolean requested);

    /**
     * Set whether the resources for this work order have been requested.
     *
     * @return true when the resources are requested.
     */
    boolean isRequested();

    /**
     * Executed when a work order is completed.
     * <p>
     * Override this when something need to be done when the work order is completed
     *
     * @param colony  in which the work order exist
     * @param citizen citizen that completed the work order
     */
    void onCompleted(IColony colony, ICitizenData citizen);

    /**
     * Executed when a work order is removed.
     * <p>
     * Override this when something need to be done when the work order is removed
     *
     * @param colony in which the work order exist
     */
    void onRemoved(IColony colony);

    /**
     * Check if this workOrder can be resolved by an existing builder.
     *
     * @param colony the colony to check in.
     * @param level  the new level of the building.
     * @return true if so.
     */
    boolean canBeResolved(IColony colony, int level);

    /**
     * Check if this workOrder can be resolved by an existing builder by distance.
     *
     * @param colony the colony to check in.
     * @param level  the new level of the building.
     * @return true if so.
     */
    boolean tooFarFromAnyBuilder(IColony colony, int level);

    /**
     * Checks if a builder may accept this workOrder while ignoring the distance to the builder.
     *
     * @param builderLocation position of the builders own hut.
     * @param builderLevel    level of the builders hut.
     * @return true if so.
     */
    public boolean canBuildIgnoringDistance(@NotNull IBuilding building, @NotNull final BlockPos builderLocation, final int builderLevel);

    /**
     * Sets the building stage of the workorder
     *
     * @param stage
     */
    void setStage(BuildingProgressStage stage);

    /**
     * The most huts that can help with one work order, next to the hut that claimed it.
     */
    int MAX_HELPERS = 3;

    /**
     * Add a hut that helps with this order. The structure is split again between all huts working on it.
     *
     * @param builder the position of the helping hut.
     */
    void addHelper(@NotNull BlockPos builder);

    /**
     * Take a hut off this order. If it was the hut that claimed the order, the first helper takes over the claim, or the order is unclaimed if
     * there is no helper. The structure is split again between the huts that are left.
     *
     * @param builder the position of the hut.
     */
    void removeBuilder(@NotNull BlockPos builder);

    /**
     * Changes each time the structure is split differently. Not saved.
     *
     * @return the current version.
     */
    int getSplitVersion();

    /**
     * Find out again who works on this order: the builders of all huts working on it, apart from those who are sick (unless all are). The structure
     * is split again if somebody joined or left.
     *
     * @param colony the colony of the order.
     */
    void updateWorkers(@NotNull IColony colony);

    /**
     * The citizens that work on this order as of the last {@link #updateWorkers(IColony)}. The first one leads: it does what can't be split, and
     * finishes the order.
     *
     * @return an unmodifiable list of citizen ids.
     */
    @NotNull
    List<Integer> getWorkers();

    /**
     * Whether the structure is split between several builders, of one hut or of several.
     *
     * @return true if so.
     */
    default boolean isSplit()
    {
        return getWorkers().size() > 1;
    }

    /**
     * Get the citizen that has to work on a position of the structure.
     *
     * @param localPos the position in the (rotated) blueprint.
     * @return the citizen id, 0 if nobody works on the order.
     */
    int getWorkerFor(@NotNull BlockPos localPos);

    /**
     * Remember that a citizen has finished its part of the current stage. Forgotten when the stage or the split changes.
     *
     * @param citizenId the id of the citizen.
     */
    void setStageDone(int citizenId);

    /**
     * Whether a citizen has finished its part of the current stage.
     *
     * @param citizenId the id of the citizen.
     * @return true if so.
     */
    boolean isStageDone(int citizenId);

    /**
     * Whether everybody working on this order has finished their part of the current stage.
     *
     * @return true if so.
     */
    boolean isStageDoneByAll();

    /**
     * Whether the blueprint is being loaded right now.
     *
     * @return true if so.
     */
    boolean isBlueprintLoading();
}
