package com.minecolonies.core.colony.advice;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Something worth building.
 *
 * @param type          path of the registry name of the type of building.
 * @param pos           the building to build or upgrade, or null if the player has to place a new one.
 * @param level         the level it should get.
 * @param goal          what it helps most with.
 * @param score         how much it helps, only good for comparing.
 * @param happinessGain by how much the overall happiness is expected to rise, out of 10.
 * @param reason        why, the last part of a translation key.
 * @param reasonArgs    what to put into the reason: numbers, or a {@link TypeName}.
 * @param needsResearch whether research has to unlock it first.
 */
public record Advice(
    String type,
    @Nullable BlockPos pos,
    int level,
    Goal goal,
    double score,
    double happinessGain,
    String reason,
    List<Object> reasonArgs,
    boolean needsResearch)
{
    /**
     * What makes a town better.
     */
    public enum Goal
    {
        HAPPINESS,
        GROWTH,
        RESOURCES
    }

    /**
     * Stands for the name of a type of building in a reason.
     */
    public record TypeName(String type) {}
}
