package com.minecolonies.core.util;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Splits the work places of a hut (furnaces, brewing stands, barrels, ...) between the workers who have the same job there, so that two of them don't get in
 * each other's way.
 */
public final class WorkShareUtils
{
    private WorkShareUtils()
    {
        // Utility class.
    }

    /**
     * Get the colleagues of a worker: everybody who has the same job in the same hut, the worker included.
     *
     * @param worker the worker.
     * @return the colleagues, always in the same order.
     */
    @NotNull
    public static List<ICitizenData> getColleagues(@NotNull final ICitizenData worker)
    {
        final List<ICitizenData> colleagues = new ArrayList<>();
        final IBuilding building = worker.getWorkBuilding();
        if (building != null && worker.getJob() != null)
        {
            for (final ICitizenData citizen : building.getAllAssignedCitizen())
            {
                if (citizen.getJob() != null && citizen.getJob().getClass() == worker.getJob().getClass())
                {
                    colleagues.add(citizen);
                }
            }
        }
        colleagues.sort(Comparator.comparingInt(ICitizenData::getId));
        return colleagues;
    }

    /**
     * Get the places which belong to one worker alone. Used where the worker relies on nobody else touching the place, such as a furnace with their order in it.
     *
     * @param places all places of the hut.
     * @param worker the worker.
     * @return the worker's own places, or all places if there are too few for everybody to get one.
     */
    @NotNull
    public static <T> List<T> ownShare(@NotNull final Collection<T> places, @NotNull final ICitizenData worker)
    {
        final List<ICitizenData> colleagues = getColleagues(worker);
        final int index = colleagues.indexOf(worker);
        if (index < 0 || colleagues.size() < 2 || places.size() < colleagues.size())
        {
            return new ArrayList<>(places);
        }

        final List<T> share = new ArrayList<>();
        int i = 0;
        for (final T place : places)
        {
            if (i++ % colleagues.size() == index)
            {
                share.add(place);
            }
        }
        return share;
    }

    /**
     * Get all places, the worker's own share first. Used where everybody may use every place, and it is only about not running to the same one.
     *
     * @param places all places of the hut.
     * @param worker the worker.
     * @return all places, in the order the worker should look at them.
     */
    @NotNull
    public static <T> List<T> ownShareFirst(@NotNull final Collection<T> places, @NotNull final ICitizenData worker)
    {
        final List<T> ordered = ownShare(places, worker);
        for (final T place : places)
        {
            if (!ordered.contains(place))
            {
                ordered.add(place);
            }
        }
        return ordered;
    }
}
