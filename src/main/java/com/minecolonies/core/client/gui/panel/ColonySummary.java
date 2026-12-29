package com.minecolonies.core.client.gui.panel;

import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.colony.workorders.IWorkOrder;
import com.minecolonies.api.colony.workorders.IWorkOrderView;
import com.minecolonies.core.colony.buildings.moduleviews.BuildingResourcesModuleView;
import com.minecolonies.core.colony.buildings.utils.BuildingBuilderResource;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The state of a colony at a glance.
 *
 * @param name         its name.
 * @param citizens     how many people live there.
 * @param citizenLimit how many could.
 * @param happiness    overall happiness, out of 10.
 * @param jobless      grown-ups without a job.
 * @param children     children.
 * @param sick         sick people.
 * @param attention    people who can't go on without the player, by name.
 * @param builders     the builder's huts with a builder.
 * @param projects     what they build, most important first.
 * @param queued       work orders no builder has started.
 * @param requests     requests that wait for a player.
 * @param buildings    how many buildings there are.
 * @param day          how many days the colony exists.
 * @param raid         whether it is under attack.
 */
public record ColonySummary(
    String name,
    int citizens,
    int citizenLimit,
    double happiness,
    int jobless,
    int children,
    int sick,
    List<ICitizenDataView> attention,
    List<BuildingBuilder.View> builders,
    List<Project> projects,
    int queued,
    int requests,
    int buildings,
    int day,
    boolean raid)
{
    /**
     * Highest value of the overall happiness.
     */
    public static final int MAX_HAPPINESS = 10;

    /**
     * What a builder is working on.
     *
     * @param order    the work order.
     * @param hut      the builder's hut.
     * @param progress how much is built, in percent.
     */
    public record Project(IWorkOrderView order, BuildingBuilder.View hut, int progress) {}

    /**
     * Take stock of a colony.
     *
     * @param colony the colony.
     * @return its state right now.
     */
    public static ColonySummary of(final IColonyView colony)
    {
        int jobless = 0;
        int children = 0;
        int sick = 0;
        final List<ICitizenDataView> attention = new ArrayList<>();
        for (final ICitizenDataView citizen : colony.getCitizens().values())
        {
            if (citizen.isChild())
            {
                children++;
            }
            else if (citizen.getJobView() == null)
            {
                jobless++;
            }
            if (citizen.isSick())
            {
                sick++;
            }
            if (citizen.hasBlockingInteractions())
            {
                attention.add(citizen);
            }
        }
        attention.sort(Comparator.comparing(ICitizenDataView::getName));

        final List<BuildingBuilder.View> builders = builderHuts(colony).stream().filter(hut -> !hut.getAllAssignedCitizens().isEmpty()).toList();
        final List<Project> projects = new ArrayList<>();
        for (final BuildingBuilder.View hut : builders)
        {
            final IWorkOrderView order = projectOf(hut);
            // A project several builders share counts once, for the one who leads it.
            if (order != null && order.getClaimedBy().equals(hut.getPosition()))
            {
                projects.add(new Project(order, hut, resourcesOf(hut).getProgress()));
            }
        }
        projects.sort(Comparator.comparing(Project::order, IWorkOrder.WORK_ORDER_COMPARATOR));

        return new ColonySummary(colony.getName(),
            colony.getCitizens().size(),
            colony.getCitizenCountLimit(),
            colony.getOverallHappiness(),
            jobless,
            children,
            sick,
            attention,
            builders,
            projects,
            (int) colony.getWorkOrders().stream().filter(order -> projects.stream().noneMatch(project -> project.order().getID() == order.getID())).count(),
            ColonyRequests.waiting(colony, true).size(),
            colony.getClientBuildingManager().getBuildings().size(),
            colony.getDay(),
            colony.isRaiding());
    }

    /**
     * How many builders have something to do, helpers included.
     *
     * @return the amount.
     */
    public int buildersAtWork()
    {
        return (int) builders.stream().filter(hut -> projectOf(hut) != null).count();
    }

    /**
     * The builder's huts of a colony, those with a builder first.
     *
     * @param colony the colony.
     * @return a new list.
     */
    static List<BuildingBuilder.View> builderHuts(final IColonyView colony)
    {
        final List<BuildingBuilder.View> huts = new ArrayList<>();
        for (final IBuildingView building : colony.getClientBuildingManager().getBuildings().values())
        {
            if (building instanceof final BuildingBuilder.View hut)
            {
                huts.add(hut);
            }
        }
        huts.sort(Comparator.comparing((BuildingBuilder.View hut) -> hut.getAllAssignedCitizens().isEmpty())
            .thenComparing(BuildingBuilder.View::getWorkerName)
            .thenComparing(BuildingBuilder.View::getPosition, BlockPos::compareTo));
        return huts;
    }

    /**
     * What a hut needs for its project.
     *
     * @param hut the builder's hut.
     * @return the module.
     */
    static BuildingResourcesModuleView resourcesOf(final IBuildingView hut)
    {
        return hut.getModuleViewByType(BuildingResourcesModuleView.class);
    }

    /**
     * What a hut works on.
     *
     * @param hut the builder's hut.
     * @return the work order, or null if there is none.
     */
    @Nullable
    static IWorkOrderView projectOf(final IBuildingView hut)
    {
        final BuildingResourcesModuleView resources = resourcesOf(hut);
        return resources == null || resources.getWorkOrderId() <= 0 ? null : hut.getColony().getWorkOrder(resources.getWorkOrderId());
    }

    /**
     * How much of what a hut still needs is already there.
     *
     * @param hut the builder's hut.
     * @return the share in percent, 100 if it needs nothing.
     */
    static int suppliedPercent(final IBuildingView hut)
    {
        long needed = 0;
        long available = 0;
        for (final BuildingBuilderResource resource : resourcesOf(hut).getResources().values())
        {
            needed += resource.getAmount();
            available += Math.min(resource.getAvailable(), resource.getAmount());
        }
        return needed == 0 ? 100 : (int) (available * 100 / needed);
    }
}
