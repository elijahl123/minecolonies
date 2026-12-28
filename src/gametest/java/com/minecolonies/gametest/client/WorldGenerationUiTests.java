package com.minecolonies.gametest.client;

import com.minecolonies.api.util.constant.Constants;
import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.minecolonies.gametest.client.UiTestSupport.assertThat;
import static com.minecolonies.gametest.client.UiTestSupport.screenshot;

/**
 * UI-21 (docs/e2e-tests/ui.md): creates a singleplayer world with normal terrain, as a player does. All other tests use flat worlds, where
 * MineColonies' structures never look at noise terrain.
 */
final class WorldGenerationUiTests
{
    private static final Logger LOGGER = LoggerFactory.getLogger(WorldGenerationUiTests.class);

    private static final String SEED = "26410";

    /**
     * How far to search for a structure, in structure placement regions.
     */
    private static final int SEARCH_RADIUS = 30;

    /**
     * Chunks generated around each structure and around the origin of each dimension.
     */
    private static final int STRUCTURE_CHUNKS = 5;
    private static final int ORIGIN_CHUNKS    = 10;

    private WorldGenerationUiTests()
    {
    }

    static void normalWorld(final ClientGameTestContext context, final List<Path> shots)
    {
        try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> settings.setSeed(SEED)).create())
        {
            final TestServerContext server = world.getServer();
            server.runOnServer(s -> {
                generate(s.overworld(), ChunkPos.ZERO, ORIGIN_CHUNKS);
                generate(s.getLevel(Level.NETHER), ChunkPos.ZERO, ORIGIN_CHUNKS);
            });

            final List<Identifier> structures = server.computeOnServer(s -> s.registryAccess().lookupOrThrow(Registries.STRUCTURE).listElements()
              .map(h -> h.key().identifier()).filter(id -> id.getNamespace().equals(Constants.MOD_ID)).sorted().toList());
            assertThat(!structures.isEmpty(), "MineColonies has no structures");

            final List<Identifier> missing = new ArrayList<>();
            for (final Identifier id : structures)
            {
                final BlockPos found = server.computeOnServer(s -> generateNearest(s.overworld(), id) instanceof final BlockPos pos
                                                                     ? pos : generateNearest(s.getLevel(Level.NETHER), id));
                LOGGER.info("UI-21 {}: {}", id, found == null ? "not found" : "generated at " + found.toShortString());
                if (found == null)
                {
                    missing.add(id);
                }
            }
            context.waitTicks(40);
            shots.add(screenshot(context, "ui21-normal-world"));
            assertThat(missing.isEmpty(), "Structures not found within " + SEARCH_RADIUS + " regions of the origin: " + missing);
        }
    }

    /**
     * Finds the structure nearest to the origin and generates the chunks around it.
     *
     * @return its position, or null if there is none in range.
     */
    private static BlockPos generateNearest(final ServerLevel level, final Identifier id)
    {
        final Holder<Structure> structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(id).orElseThrow();
        final Pair<BlockPos, Holder<Structure>> nearest =
          level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(structure), BlockPos.ZERO, SEARCH_RADIUS, false);
        if (nearest == null)
        {
            return null;
        }
        final ChunkPos center = ChunkPos.containing(nearest.getFirst());
        generate(level, center, STRUCTURE_CHUNKS);
        final LevelChunk chunk = level.getChunk(center.x(), center.z());
        final StructureStart start = chunk.getStartForStructure(structure.value());
        assertThat(start != null && !start.getPieces().isEmpty(), id + " has no pieces in chunk " + center);
        return nearest.getFirst();
    }

    private static void generate(final ServerLevel level, final ChunkPos center, final int radius)
    {
        for (int x = -radius; x <= radius; x++)
        {
            for (int z = -radius; z <= radius; z++)
            {
                level.getChunk(center.x() + x, center.z() + z);
            }
        }
    }
}
