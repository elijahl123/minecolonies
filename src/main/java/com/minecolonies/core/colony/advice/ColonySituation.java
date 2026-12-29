package com.minecolonies.core.colony.advice;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * What the {@link ColonyAdvisor} has to know about a colony. Plain values, so that it doesn't matter where they come from.
 *
 * @param citizens      how many people live there, children included.
 * @param citizenLimit  how many have a place to live.
 * @param citizenCap    how many research and configuration allow.
 * @param happiness     overall happiness, out of 10.
 * @param jobless       grown-ups without a job.
 * @param homeless      people without a home.
 * @param sick          sick people.
 * @param guards        how many of the people are guards.
 * @param children      children.
 * @param pupils        how many of the children go to school.
 * @param moods         what the happiness is made of, by the id of the modifier.
 * @param sites         the buildings.
 * @param waitingOrders work orders no builder has started.
 * @param requests      requests that wait for a player, counted by the type of the building that could take care of them.
 * @param output        what is produced per citizen and day, by the type of the building. Nothing for a type that isn't known well enough yet.
 * @param locked        types of buildings that need research first.
 */
public record ColonySituation(
    int citizens,
    int citizenLimit,
    int citizenCap,
    double happiness,
    int jobless,
    int homeless,
    int sick,
    int guards,
    int children,
    int pupils,
    @NotNull Map<String, Mood> moods,
    @NotNull List<Site> sites,
    int waitingOrders,
    @NotNull Map<String, Integer> requests,
    @NotNull Map<String, Double> output,
    @NotNull Set<String> locked)
{
    /**
     * One part of the happiness, on average over all citizens.
     *
     * @param factor 1 is neutral, more is better.
     * @param weight how much it counts.
     */
    public record Mood(double factor, double weight) {}

    /**
     * A building of the colony.
     *
     * @param pos        where it is.
     * @param type       path of the registry name of its type, see {@link com.minecolonies.api.colony.buildings.ModBuildings}.
     * @param level      its level, 0 if it is only placed.
     * @param maxLevel   the highest level it can have.
     * @param staff      how many people work there.
     * @param jobs       how many could.
     * @param residents  how many people live there. Only counted for residences.
     * @param ordered    whether there is a work order for it.
     * @param upgradable whether the next level is allowed by research and by the building it belongs to.
     */
    public record Site(BlockPos pos, String type, int level, int maxLevel, int staff, int jobs, int residents, boolean ordered, boolean upgradable)
    {
        /**
         * Whether a work order for the next level would be accepted.
         */
        boolean canGrow()
        {
            return level > 0 && level < maxLevel && upgradable && !ordered;
        }

        /**
         * Whether there is work for more people.
         */
        boolean hasVacancy()
        {
            return level > 0 && staff < jobs;
        }
    }

    /**
     * The buildings of a type.
     */
    Stream<Site> sites(final String type)
    {
        return sites.stream().filter(site -> site.type().equals(type));
    }
}
