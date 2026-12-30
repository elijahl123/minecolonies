package com.minecolonies.core.colony.workorders;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.util.BlockInfo;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Splits a blueprint between several builders: strips across its longer horizontal side, each with about the same number of blocks. A builder who
 * is done early can get slices of another one's strip.
 */
final class SharedBuildSplit
{
    private final Blueprint      blueprint;
    private final RotationMirror rotationMirror;

    /**
     * If the strips follow each other along x (else z).
     */
    private final boolean alongX;

    /**
     * The part each column or row of the blueprint belongs to.
     */
    private final int[] parts;

    /**
     * @param blueprint the blueprint, already rotated.
     * @param count     the number of builders.
     */
    SharedBuildSplit(@NotNull final Blueprint blueprint, final int count)
    {
        this.blueprint = blueprint;
        this.rotationMirror = blueprint.getRotationMirror();
        this.alongX = blueprint.getSizeX() >= blueprint.getSizeZ();
        this.parts = new int[alongX ? blueprint.getSizeX() : blueprint.getSizeZ()];

        // Every slice counts for something, as clearing empty space is work too.
        final long[] work = new long[parts.length];
        java.util.Arrays.fill(work, 1);
        long total = parts.length;
        for (final BlockInfo info : blueprint.getBlockInfoAsList())
        {
            if (info.getState() != null && !info.getState().isAir())
            {
                work[coordinate(info.getPos())]++;
                total++;
            }
        }

        long before = 0;
        for (int i = 0; i < parts.length; i++)
        {
            // The part that the middle of this slice falls into. x2 to stay with whole numbers.
            parts[i] = (int) Math.min(count - 1, (2 * before + work[i]) * count / (2 * total));
            before += work[i];
        }
    }

    /**
     * Whether this split was made for the blueprint in its current rotation.
     */
    boolean isFor(@NotNull final Blueprint other)
    {
        return other == blueprint && other.getRotationMirror() == rotationMirror;
    }

    /**
     * @param localPos position in the blueprint.
     * @return the index of the builder that has to work on it.
     */
    int getPart(@NotNull final BlockPos localPos)
    {
        return parts[Math.clamp(coordinate(localPos), 0, parts.length - 1)];
    }

    /**
     * Give up to half of the unfinished work of one builder to another one, so that both are done at about the same time. The slices next to the ones the other builder has are moved first.
     *
     * @param from the index of the builder that gets less to do.
     * @param to   the index of the builder that gets more to do.
     * @param work the amount of unfinished work of each slice.
     * @param head the work that the first builder gets done until the other one has fetched the materials.
     * @param min  the least amount of work worth moving.
     * @return true if something was moved.
     */
    boolean moveWork(final int from, final int to, final long[] work, final long head, final long min)
    {
        final List<Integer> slices = new ArrayList<>();
        long total = 0;
        long fromCenter = 0;
        long toCenter = 0;
        int fromCount = 0;
        int toCount = 0;
        for (int i = 0; i < parts.length; i++)
        {
            if (parts[i] == from)
            {
                fromCenter += i;
                fromCount++;
                if (work[i] > 0)
                {
                    slices.add(i);
                    total += work[i];
                }
            }
            else if (parts[i] == to)
            {
                toCenter += i;
                toCount++;
            }
        }
        if (toCount > 0 && toCenter * fromCount > fromCenter * toCount)
        {
            Collections.reverse(slices);
        }

        // The last slice always stays.
        long moved = 0;
        int count = 0;
        while (count < slices.size() - 1 && 2 * (moved + work[slices.get(count)]) + head <= total)
        {
            moved += work[slices.get(count)];
            count++;
        }
        if (moved < min)
        {
            return false;
        }
        slices.subList(0, count).forEach(slice -> parts[slice] = to);
        return true;
    }

    /**
     * @return the number of slices.
     */
    int size()
    {
        return parts.length;
    }

    /**
     * Get the slice a position belongs to. Doesn't depend on who works on it.
     *
     * @param blueprint the blueprint, already rotated.
     * @param localPos  the position in it.
     * @return the index of the slice.
     */
    static int slice(@NotNull final Blueprint blueprint, @NotNull final BlockPos localPos)
    {
        return blueprint.getSizeX() >= blueprint.getSizeZ() ? localPos.getX() : localPos.getZ();
    }

    private int coordinate(final BlockPos localPos)
    {
        return alongX ? localPos.getX() : localPos.getZ();
    }
}
