package com.minecolonies.gametest.suites;

import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import com.minecolonies.gametest.framework.ColonyFixture;
import com.minecolonies.gametest.framework.TestFlow;
import com.minecolonies.gametest.suites.construction.ConstructionSupport;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.TreeMap;

/**
 * Several builder's huts working on one project (the Help button of the hut's work order list).
 */
public class SharedConstructionTests
{
    private static final BlockPos[] HUTS = {
      new BlockPos(12, ColonyFixture.GROUND_Y, 12), new BlockPos(52, ColonyFixture.GROUND_Y, 12), new BlockPos(12, ColonyFixture.GROUND_Y, 52)};
    private static final BlockPos   SITE = new BlockPos(52, ColonyFixture.GROUND_Y, 52);

    /**
     * Ticks in which the colony hands out work at least once.
     */
    private static final int IDLE = 1100;

    /**
     * What each test works with. The first hut claims the project, the others help.
     */
    private static final class Site
    {
        private final ColonyFixture     fixture;
        private final BuildingBuilder[] huts;
        private final ICitizenData[]    builders;
        private IColony           colony;
        private IBuilding         target;
        private IBuilding         secondTarget;
        private Blueprint         blueprint;
        private IBuilderWorkOrder order;
        private long              start;
        private int               skill = 40;
        private int               waited;

        private Site(final ColonyFixture fixture, final int count)
        {
            this.fixture = fixture;
            this.huts = new BuildingBuilder[count];
            this.builders = new ICitizenData[count];
        }

        /**
         * Colony with a residence to build. Only the first hut has a builder, so that hut claims the order.
         */
        private void setUp(final boolean materials)
        {
            colony = fixture.createColony();
            fixture.setMoveIn(false);
            for (int i = 0; i < huts.length; i++)
            {
                huts[i] = (BuildingBuilder) fixture.placeBuilding(ModBuildings.builder.get(), 1, HUTS[i]);
            }
            target = ConstructionSupport.placeHutForConstruction(fixture, ModBuildings.home.get(), SITE);
            blueprint = ConstructionSupport.blueprint(fixture.level(), ConstructionSupport.subPath("residence1"));
            for (final BuildingBuilder hut : huts)
            {
                if (materials)
                {
                    fixture.fillBuilding(hut, ConstructionSupport.materials(fixture.level(), blueprint, target.getPosition()).toArray(ItemStack[]::new));
                }
                fixture.fillBuilding(hut, ConstructionSupport.builderKit());
            }
            builders[0] = fixture.spawnCitizen(40, huts[0], null);
            order = (IBuilderWorkOrder) fixture.addWorkOrder(WorkOrderType.BUILD, target);
            start = fixture.level().getGameTime();
        }

        /**
         * Another residence to build.
         */
        private IBuilderWorkOrder addSecondProject()
        {
            if (secondTarget == null)
            {
                secondTarget = ConstructionSupport.placeHutForConstruction(fixture, ModBuildings.home.get(), HUTS[2]);
            }
            return (IBuilderWorkOrder) fixture.addWorkOrder(WorkOrderType.BUILD, secondTarget);
        }

        private void hireHelpers()
        {
            for (int i = 1; i < huts.length; i++)
            {
                builders[i] = fixture.spawnCitizen(skill, huts[i], null);
            }
        }

        private void help()
        {
            for (int i = 1; i < huts.length; i++)
            {
                huts[i].startHelping(order.getID(), fixture.owner());
            }
        }

        private int placed(final int i)
        {
            return huts[i].getModule(com.minecolonies.core.colony.buildings.modules.BuildingModules.STATS_MODULE)
              .getBuildingStatisticsManager().getStatTotal(com.minecolonies.api.util.constant.StatisticsConstants.BLOCKS_PLACED);
        }

        /**
         * Saves and loads the colony and takes over its new objects.
         *
         * @return the blocks each builder had placed until then.
         */
        private int[] saveAndReload(final GameTestHelper helper)
        {
            final int id = order.getID();
            final int[] placed = new int[huts.length];
            colony = ColonyConnectionsRobustnessTests.saveAndReload(colony, helper.getLevel());
            order = (IBuilderWorkOrder) colony.getWorkManager().getWorkOrder(id);
            for (int i = 0; i < huts.length; i++)
            {
                huts[i] = (BuildingBuilder) colony.getServerBuildingManager().getBuilding(huts[i].getPosition());
                builders[i] = colony.getCitizenManager().getCivilian(builders[i].getId());
                placed[i] = placed(i);
            }
            return placed;
        }

        private boolean done()
        {
            // A builder at the start of a stage, apart from the moment when it begins, waits for somebody.
            for (int i = 0; i < huts.length; i++)
            {
                final var progress = builders[i] == null ? null : huts[i].getProgress(builders[i]);
                if (progress != null && progress.getA().getY() < 0)
                {
                    waited++;
                }
            }
            return colony.getWorkManager().getWorkOrder(order.getID()) == null;
        }

        /**
         * Whether the first builder has more columns to build than right after the split in two halves.
         */
        private boolean takenOver()
        {
            final int first = order.getWorkers().getFirst();
            final long own = blueprint().getBlockInfoAsList().stream().filter(info -> order.getWorkerFor(info.getPos()) == first).count();
            return own * 100 > blueprint().getBlockInfoAsList().size() * 65L;
        }

        private Blueprint blueprint()
        {
            return order.getBlueprint();
        }

        /**
         * Solid blocks of the building that are there already. Without dirt, that is also what the site is made of.
         */
        private java.util.Set<BlockPos> standing()
        {
            final BlockPos corner = target.getPosition().subtract(blueprint.getPrimaryBlockOffset());
            return blueprint.getBlockInfoAsList().stream()
              .filter(info -> info.getState() != null && com.ldtteam.structurize.util.BlockUtils.canBlockFloatInAir(info.getState())
                                && !info.getState().is(net.minecraft.world.level.block.Blocks.DIRT) && !info.getState().is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)
                                && fixture.level().getBlockState(corner.offset(info.getPos())).is(info.getState().getBlock()))
              .map(info -> corner.offset(info.getPos()))
              .collect(java.util.stream.Collectors.toSet());
        }

        private String describe()
        {
            final StringBuilder text = new StringBuilder("stage " + order.getStage() + ", claimed by " + order.getClaimedBy() + ", helpers " + order.getHelpers());
            for (int i = 0; i < huts.length; i++)
            {
                text.append("\n  hut ").append(i).append(": placed ").append(placed(i)).append(", stages done ").append(order.getStagesDone(builders[i] == null ? 0 : builders[i].getId(), -1))
                  .append(", progress ").append(huts[i].getProgress(builders[i]) == null ? "-" : huts[i].getProgress(builders[i]).getA() + " " + huts[i].getProgress(builders[i]).getB())
                  .append(", ").append(ConstructionSupport.describeBuilder(huts[i], builders[i]));
            }
            return text.toString();
        }

        private TestFlow finish(final TestFlow flow)
        {
            return flow.awaitUntil("work order done and removed", 40000, this::done, this::describe)
              .run("log the time", () -> org.slf4j.LoggerFactory.getLogger(SharedConstructionTests.class)
                .info("SHARED: {} hut(s), skill of the helpers {}: {} ticks, waited {}, placed {}", huts.length, skill, fixture.level().getGameTime() - start, waited,
                  java.util.stream.IntStream.range(0, huts.length).mapToObj(i -> String.valueOf(placed(i))).toList()))
              .check("residence is level 1", () -> colony.getServerBuildingManager().getBuilding(target.getPosition()).getBuildingLevel() == 1, () -> "not")
              .check("world matches the blueprint", () -> ConstructionSupport.mismatches(fixture.level(), blueprint, target.getPosition(), 10).isEmpty(),
                () -> String.join("; ", ConstructionSupport.mismatches(fixture.level(), blueprint, target.getPosition(), 10)))
              .check("all huts are free again", () -> java.util.Arrays.stream(huts).noneMatch(BuildingBuilder::hasWorkOrder), this::describe);
        }
    }

    /**
     * Materials still needed, by item, over all huts.
     */
    private static Map<String, Integer> needed(final BuildingBuilder... huts)
    {
        final Map<String, Integer> result = new TreeMap<>();
        for (final BuildingBuilder hut : huts)
        {
            hut.getNeededResources().forEach((key, resource) -> result.merge(key, resource.getAmount(), Integer::sum));
        }
        return result;
    }

    /**
     * One builder alone, to compare the time with.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void shared00_oneBuilder(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 1);
        site.finish(site.fixture.flow().run("set up", () -> site.setUp(true))).succeed();
    }

    /**
     * Two helpers join before anything is placed: all three place blocks and the building is complete.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void shared01_threeBuilders(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 3);
        site.finish(site.fixture.flow()
            .run("set up", () -> site.setUp(true))
            .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
            .run("helpers join", () -> {
                site.hireHelpers();
                site.help();
            })
            .check("both help", () -> site.order.getHelpers().size() == 2 && site.huts[1].isHelping() && site.huts[2].isHelping(), site::describe))
          .check("everybody placed blocks", () -> site.placed(0) > 0 && site.placed(1) > 0 && site.placed(2) > 0, site::describe)
          .succeed();
    }

    /**
     * The materials lists of the huts add up to the list of a single builder: nothing twice, nothing missing. Also after a helper left again.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 12000, skyAccess = true)
    public void shared02_materialsAreSplit(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        final Map<String, Integer> alone = new TreeMap<>();
        site.fixture.flow()
          .run("set up", () -> site.setUp(false))
          .awaitUntil("the single builder's list is complete", 3000, () -> site.order.isRequested(), site::describe)
          .run("helper joins", () -> {
              alone.putAll(needed(site.huts[0]));
              site.hireHelpers();
              site.help();
          })
          .idle(5)
          .awaitUntil("both lists together are the single builder's list", 4000,
            () -> !site.huts[1].getNeededResources().isEmpty() && needed(site.huts).equals(alone), () -> "alone " + alone + ", split " + needed(site.huts) + site.describe())
          .check("both have a part", () -> needed(site.huts[0]).size() > 0 && !needed(site.huts[0]).equals(alone), site::describe)
          .idle(400)
          .check("the lists stay like that", () -> needed(site.huts).equals(alone), () -> "alone " + alone + ", split " + needed(site.huts))
          .run("helper leaves", () -> site.huts[1].stopHelping(site.order.getID()))
          .check("helper has nothing left to get", () -> !site.huts[1].hasWorkOrder() && needed(site.huts[1]).isEmpty()
                                                       && ConstructionSupport.openStackRequests(site.huts[1]).isEmpty(), site::describe)
          .awaitUntil("the first builder's list is complete again", 4000, () -> needed(site.huts[0]).equals(alone),
            () -> "alone " + alone + ", now " + needed(site.huts[0]))
          .succeed();
    }

    /**
     * A helper leaves in the middle of the walls: the first builder finishes the helper's part.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared03_helperLeaves(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        site.finish(joinAndWaitForWalls(site)
            .run("helper stops", () -> site.huts[1].stopHelping(site.order.getID()))
            .check("only the first hut is left", () -> !site.order.isShared() && site.huts[0].hasWorkOrder() && !site.huts[1].hasWorkOrder(), site::describe))
          .succeed();
    }

    /**
     * The first builder is fired in the middle of the walls: the helper takes the project over.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared04_firstBuilderLeaves(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        site.finish(joinAndWaitForWalls(site)
            .run("fire the first builder", () -> site.huts[0].getModule(WorkerBuildingModule.class).removeCitizen(site.builders[0]))
            .awaitUntil("the helper has the project", 600, () -> site.order.getClaimedBy().equals(site.huts[1].getID()) && !site.order.isShared(), site::describe))
          .succeed();
    }

    /**
     * Save and load in the middle of the walls: both go on and finish.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared05_saveAndReload(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        final int[] placed = new int[2];
        site.finish(joinAndWaitForWalls(site)
            .run("save and load the colony", () -> System.arraycopy(site.saveAndReload(helper), 0, placed, 0, 2))
            .check("the project is still shared", () -> site.order.isShared() && site.huts[0].hasWorkOrder() && site.huts[1].isHelping(), site::describe))
          .check("both went on", () -> site.placed(0) > placed[0] && site.placed(1) > placed[1], site::describe)
          .succeed();
    }

    /**
     * Save and load in the middle of the walls: a single builder goes on and finishes.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared07_saveAndReloadAlone(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 1);
        final int[] placed = new int[1];
        site.finish(site.fixture.flow()
            .run("set up", () -> site.setUp(true))
            .awaitUntil("some walls", 20000, () -> site.order.getStage() == BuildingProgressStage.BUILD_SOLID && site.placed(0) > 15, site::describe)
            .run("save and load the colony", () -> placed[0] = site.saveAndReload(helper)[0])
            .check("the hut still has the project", () -> site.huts[0].hasWorkOrder(), site::describe))
          .check("went on", () -> site.placed(0) > placed[0], site::describe)
          .succeed();
    }

    /**
     * The order is cancelled: both huts are free and ask for nothing more. Also: who can't help is refused.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 6000, skyAccess = true)
    public void shared06_cancelAndRefusals(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        site.fixture.flow()
          .run("set up", () -> site.setUp(false))
          .run("help without a builder", site::help)
          .check("refused", () -> !site.order.isShared(), site::describe)
          .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
          .run("help", () -> {
              site.hireHelpers();
              site.huts[0].startHelping(site.order.getID(), site.fixture.owner());
              site.help();
              site.help();
          })
          .check("joined once, the first hut can't help itself", () -> site.order.getHelpers().size() == 1 && site.huts[1].isHelping(), site::describe)
          .awaitUntil("the helper has a materials list", 4000, () -> !needed(site.huts[1]).isEmpty(), site::describe)
          .run("cancel the project", () -> site.colony.getWorkManager().removeWorkOrder(site.order.getID()))
          .idle(100)
          .check("both huts are free", () -> !site.huts[0].hasWorkOrder() && !site.huts[1].hasWorkOrder() && needed(site.huts).isEmpty()
                                               && ConstructionSupport.openStackRequests(site.huts[0]).isEmpty() && ConstructionSupport.openStackRequests(site.huts[1]).isEmpty(),
            site::describe)
          .succeed();
    }

    /**
     * Two builders with nothing to do join by themselves and the building gets done.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void shared08_idleBuildersJoin(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 3);
        site.finish(site.fixture.flow()
            .run("set up", () -> {
                site.setUp(true);
                site.hireHelpers();
            })
            .awaitUntil("all three work on it", 1000, () -> site.order.getHelpers().size() == 2, site::describe))
          .check("everybody placed blocks", () -> site.placed(0) > 0 && site.placed(1) > 0 && site.placed(2) > 0, site::describe)
          .succeed();
    }

    /**
     * When idle builders join and leave by themselves: not when switched off, in manual mode or after the player took them off; they leave when
     * it is switched off. A helper the player sent stays.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 12000, skyAccess = true)
    public void shared09_idleBuildersSetting(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        site.fixture.flow()
          .run("set up, switched off", () -> {
              site.setUp(false);
              site.huts[1].getSetting(BuildingBuilder.HELP_BUILDERS).trigger();
          })
          .awaitUntil("claimed", 1000, () -> site.huts[0].hasWorkOrder(), site::describe)
          .run("hire", site::hireHelpers)
          .idle(IDLE)
          .check("stays away while switched off", () -> !site.order.isShared(), site::describe)
          .run("player sends the builder", site::help)
          .idle(IDLE)
          .check("the player's helper stays", () -> site.huts[1].isHelping() && !site.huts[1].isHelpingByItself(), site::describe)
          .run("stop, switch on", () -> {
              site.huts[1].stopHelping(site.order.getID());
              site.huts[1].getSetting(BuildingBuilder.HELP_BUILDERS).trigger();
          })
          .idle(IDLE)
          .check("doesn't come back after the player took it off", () -> !site.order.isShared(), site::describe)
          .run("a new project instead", () -> {
              site.colony.getWorkManager().removeWorkOrder(site.order.getID());
              site.huts[1].getSetting(BuildingBuilder.MODE).set(BuildingBuilder.MANUAL_SETTING);
              site.order = (IBuilderWorkOrder) site.fixture.addWorkOrder(WorkOrderType.BUILD, site.target);
          })
          .idle(IDLE)
          .check("stays away in manual mode", () -> site.order.isClaimed() && !site.order.isShared(), site::describe)
          .run("automatic mode", () -> site.huts[1].getSetting(BuildingBuilder.MODE).set(BuildingBuilder.AUTO_SETTING))
          .awaitUntil("joins", 1000, () -> site.huts[1].isHelpingByItself(), site::describe)
          .run("switch off", () -> site.huts[1].getSetting(BuildingBuilder.HELP_BUILDERS).trigger())
          .awaitUntil("leaves", 1000, () -> !site.order.isShared() && !site.huts[1].hasWorkOrder(), site::describe)
          .succeed();
    }

    /**
     * A builder that helps by itself takes a new project of its own, also one meant for its hut. One the player sent goes on helping.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 12000, skyAccess = true)
    public void shared10_ownProjectFirst(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        final IBuilderWorkOrder[] second = new IBuilderWorkOrder[1];
        site.fixture.flow()
          .run("set up", () -> site.setUp(false))
          .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
          .run("hire", site::hireHelpers)
          .awaitUntil("joins", 1000, () -> site.huts[1].isHelpingByItself(), site::describe)
          .run("second project", () -> second[0] = site.addSecondProject())
          .awaitUntil("the helper takes it", 1000, () -> second[0].getClaimedBy().equals(site.huts[1].getID()) && site.huts[1].getWorkOrder() == second[0]
                                                       && !site.order.isShared(), site::describe)
          .run("cancel it", () -> site.colony.getWorkManager().removeWorkOrder(second[0].getID()))
          .awaitUntil("helps again", 1000, () -> site.huts[1].isHelpingByItself(), site::describe)
          .run("project for this hut", () -> {
              second[0] = site.addSecondProject();
              second[0].setClaimedBy(site.huts[1].getID());
          })
          .awaitUntil("the helper does it", 1000, () -> site.huts[1].getWorkOrder() == second[0] && !site.order.isShared(), site::describe)
          .run("cancel it, player sends the builder", () -> {
              site.colony.getWorkManager().removeWorkOrder(second[0].getID());
              site.help();
              second[0] = site.addSecondProject();
          })
          .idle(IDLE)
          .check("the player's helper stays", () -> site.huts[1].getWorkOrder() == site.order && !second[0].isClaimed(), site::describe)
          .succeed();
    }

    /**
     * A helper that is much slower than the first builder: the first one takes over part of its work.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared11_slowHelper(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        site.skill = 1;
        site.finish(site.fixture.flow()
            .run("set up", () -> site.setUp(true))
            .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
            .run("helper joins", () -> {
                site.hireHelpers();
                site.help();
            }))
          .check("both placed blocks", () -> site.placed(0) > 0 && site.placed(1) > 0, site::describe)
          .succeed();
    }

    /**
     * A helper without any materials: the first builder goes on with the later stages of its own part, and then with what it takes over from the
     * helper, instead of waiting for the walls of the helper.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared12_helperWithoutMaterials(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        final int[] furthest = new int[1];
        site.finish(site.fixture.flow()
            .run("set up, materials only in the first hut", () -> {
                site.setUp(false);
                site.fixture.fillBuilding(site.huts[0],
                  ConstructionSupport.materials(site.fixture.level(), site.blueprint, site.target.getPosition()).toArray(ItemStack[]::new));
            })
            .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
            .run("helper joins", () -> {
                site.hireHelpers();
                site.help();
            })
            .awaitUntil("the first builder has more than its own half, the helper is still at the walls", 25000, () -> {
                final var progress = site.huts[0].getProgress(site.builders[0]);
                if (progress != null && progress.getB() == BuildingProgressStage.CLEAR_NON_SOLIDS)
                {
                    furthest[0]++;
                }
                return furthest[0] > 0 && site.order.getStage().ordinal() <= BuildingProgressStage.BUILD_SOLID.ordinal() && site.placed(1) == 0 && site.takenOver();
            }, site::describe)
            .run("materials for the helper", () -> site.fixture.fillBuilding(site.huts[1],
              ConstructionSupport.materials(site.fixture.level(), site.blueprint, site.target.getPosition()).toArray(ItemStack[]::new))))
          .succeed();
    }

    /**
     * The helper is still clearing its part when the first builder has walls already. A save and load, and a third builder who gets the parts split
     * again, must not make anybody clear these walls away.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared13_wallsStayWhileOthersClear(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 3);
        final java.util.Set<BlockPos> walls = new java.util.HashSet<>();
        site.finish(site.fixture.flow()
            .run("set up", () -> {
                site.setUp(true);
                site.skill = 1;
                // A lot to clear in the half further away from the hut in the corner.
                final BlockPos[] footprint = ConstructionSupport.footprint(site.blueprint, site.target.getPosition());
                for (final BlockPos pos : BlockPos.betweenClosed(footprint[0].above(2), footprint[1]))
                {
                    if (pos.getY() < footprint[0].getY() + 7 && site.fixture.level().getBlockState(pos).isAir() && isSecondHalf(site.blueprint, footprint, pos))
                    {
                        site.fixture.level().setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState());
                    }
                }
            })
            .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
            .run("one helper joins", () -> {
                site.builders[1] = site.fixture.spawnCitizen(site.skill, site.huts[1], null);
                site.huts[1].startHelping(site.order.getID(), site.fixture.owner());
            })
            .awaitUntil("walls next to a site that is being cleared", 30000,
              () -> site.order.getStage() == BuildingProgressStage.CLEAR && site.placed(0) > 40, site::describe)
            .run("save and load, another helper joins", () -> {
                site.builders[2] = site.fixture.spawnCitizen(site.skill, site.huts[2], null);
                site.saveAndReload(helper);
                walls.addAll(site.standing());
                site.huts[2].startHelping(site.order.getID(), site.fixture.owner());
            })
            .check("still clearing, with walls", () -> walls.size() > 20 && site.order.getStage() == BuildingProgressStage.CLEAR && site.order.getHelpers().size() == 2, site::describe)
            .awaitUntil("everybody is done with clearing, and no wall is gone", 30000, () -> {
                final java.util.Set<BlockPos> now = site.standing();
                if (!now.containsAll(walls))
                {
                    walls.removeAll(now);
                    throw new IllegalStateException("walls were cleared away: " + walls);
                }
                walls.addAll(now);
                return site.order.getStage() != BuildingProgressStage.CLEAR;
            }, site::describe))
          .succeed();
    }

    /**
     * Plants, a tree and a pool on the site of two builders with different speeds: all of it is gone in the end.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void shared14_clutteredSite(final GameTestHelper helper)
    {
        final Site site = new Site(ColonyFixture.create(helper), 2);
        site.skill = 10;
        site.finish(site.fixture.flow()
            .run("set up", () -> {
                site.setUp(true);
                ConstructionResearchTests.clutter(site.fixture, ConstructionSupport.footprint(site.blueprint, site.target.getPosition()), site.target.getPosition());
                for (final BuildingBuilder hut : site.huts)
                {
                    site.fixture.fillBuilding(hut, new ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                }
            })
            .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
            .run("helper joins", () -> {
                site.hireHelpers();
                site.help();
            }))
          .check("no clutter left", () -> ConstructionResearchTests.leftoverClutter(site.fixture, site.blueprint, site.target.getPosition()).isEmpty(),
            () -> "left: " + ConstructionResearchTests.leftoverClutter(site.fixture, site.blueprint, site.target.getPosition()))
          .succeed();
    }

    private static boolean isSecondHalf(final Blueprint blueprint, final BlockPos[] footprint, final BlockPos pos)
    {
        return blueprint.getSizeX() >= blueprint.getSizeZ()
                 ? pos.getX() - footprint[0].getX() > blueprint.getSizeX() / 2
                 : pos.getZ() - footprint[0].getZ() > blueprint.getSizeZ() / 2;
    }

    private static TestFlow joinAndWaitForWalls(final Site site)
    {
        return site.fixture.flow()
          .run("set up", () -> site.setUp(true))
          .awaitUntil("claimed", 600, () -> site.huts[0].hasWorkOrder(), site::describe)
          .run("helper joins", () -> {
              site.hireHelpers();
              site.help();
          })
          .awaitUntil("both have placed some walls", 20000,
            () -> site.order.getStage() == BuildingProgressStage.BUILD_SOLID && site.placed(0) > 15 && site.placed(1) > 15, site::describe);
    }
}
