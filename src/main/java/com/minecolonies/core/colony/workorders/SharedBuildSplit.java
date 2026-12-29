package com.minecolonies.core.colony.workorders;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.util.BlockInfo;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;

/**
 * Splits a blueprint between several builders: strips across its longer horizontal side, each with about the same number of blocks.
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

    private int coordinate(final BlockPos localPos)
    {
        return alongX ? localPos.getX() : localPos.getZ();
    }
}
