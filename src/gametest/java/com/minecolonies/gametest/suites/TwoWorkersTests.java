package com.minecolonies.gametest.suites;

import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.HiringMode;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.core.colony.CreativeSupply;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingMiner;
import com.minecolonies.core.entity.ai.workers.util.BuildingProgressStage;
import com.minecolonies.gametest.framework.ColonyFixture;
import com.minecolonies.gametest.framework.TestFlow;
import com.minecolonies.gametest.suites.construction.ConstructionSupport;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Huts with one worker get a second one at levels 4 and 5. Mostly: two builders of one hut on one project.
 */
public class TwoWorkersTests
{
    private static final BlockPos HUT       = new BlockPos(12, ColonyFixture.GROUND_Y, 12);
    private static final BlockPos OTHER_HUT = new BlockPos(12, ColonyFixture.GROUND_Y, 52);
    private static final BlockPos SITE      = new BlockPos(52, ColonyFixture.GROUND_Y, 52);

    /**
     * A builder's hut with several builders, and a residence to build.
     */
    private static final class Crew
    {
        private final ColonyFixture      fixture;
        private final List<ICitizenData> builders = new ArrayList<>();
        /**
         * The builders that were seen at work on their part of the walls.
         */
        private final Set<Integer>       working  = new HashSet<>();
        private IColony           colony;
        private BuildingBuilder   hut;
        private IBuilding         target;
        private Blueprint         blueprint;
        private IBuilderWorkOrder order;
        private long              start;

        private Crew(final GameTestHelper helper)
        {
            fixture = ColonyFixture.create(helper);
        }

        private void setUp(final int level, final int count, final boolean materials)
        {
            colony = fixture.createColony();
            fixture.setMoveIn(false);
            hut = (BuildingBuilder) fixture.placeBuilding(ModBuildings.builder.get(), level, HUT);
            target = ConstructionSupport.placeHutForConstruction(fixture, ModBuildings.home.get(), SITE);
            blueprint = ConstructionSupport.blueprint(fixture.level(), ConstructionSupport.subPath("residence1"));
            if (materials)
            {
                fixture.fillBuilding(hut, ConstructionSupport.materials(fixture.level(), blueprint, target.getPosition()).toArray(ItemStack[]::new));
            }
            // Nobody is hired by the colony itself.
            hut.getModule(WorkerBuildingModule.class).setHiringMode(HiringMode.MANUAL);
            for (int i = 0; i < count; i++)
            {
                hire();
            }
            order = (IBuilderWorkOrder) fixture.addWorkOrder(WorkOrderType.BUILD, target);
            start = fixture.level().getGameTime();
        }

        private void hire()
        {
            final ICitizenData builder = fixture.spawnCitizen(40, hut, null);
            for (final ItemStack tool : ConstructionSupport.builderKit())
            {
                InventoryUtils.addItemStackToItemHandler(builder.getInventory(), tool);
            }
            builders.add(builder);
        }

        private void fire(final int i)
        {
            hut.getModule(WorkerBuildingModule.class).removeCitizen(builders.remove(i));
        }

        private Map<String, Integer> needed()
        {
            final Map<String, Integer> result = new TreeMap<>();
            hut.getNeededResources().forEach((key, resource) -> result.put(key, resource.getAmount()));
            return result;
        }

        private boolean hasList(final int i)
        {
            return !hut.getNeededResources(builders.get(i)).isEmpty();
        }

        private boolean wallsUnderway()
        {
            watch();
            return order.getStage() == BuildingProgressStage.BUILD_SOLID && working.size() >= builders.size() && placed() > 40;
        }

        private void watch()
        {
            for (final ICitizenData builder : builders)
            {
                final var progress = hut.getProgress(builder);
                if (progress != null && progress.getB() == BuildingProgressStage.BUILD_SOLID && progress.getA().getY() > 0)
                {
                    working.add(builder.getId());
                }
            }
        }

        private int placed()
        {
            return hut.getModule(com.minecolonies.core.colony.buildings.modules.BuildingModules.STATS_MODULE)
              .getBuildingStatisticsManager().getStatTotal(com.minecolonies.api.util.constant.StatisticsConstants.BLOCKS_PLACED);
        }

        private boolean done()
        {
            watch();
            return colony.getWorkManager().getWorkOrder(order.getID()) == null;
        }

        private void saveAndReload(final GameTestHelper helper)
        {
            colony = ColonyConnectionsRobustnessTests.saveAndReload(colony, helper.getLevel());
            order = (IBuilderWorkOrder) colony.getWorkManager().getWorkOrder(order.getID());
            hut = (BuildingBuilder) colony.getServerBuildingManager().getBuilding(hut.getPosition());
            builders.replaceAll(builder -> colony.getCitizenManager().getCivilian(builder.getId()));
        }

        private String describe()
        {
            final StringBuilder text = new StringBuilder("stage " + order.getStage() + ", workers " + order.getWorkers() + ", placed " + placed() + ", in the hut: ");
            final var inventory = fixture.inventory(hut);
            for (int i = 0; i < inventory.getSlots(); i++)
            {
                text.append(inventory.getStackInSlot(i).isEmpty() ? "" : inventory.getStackInSlot(i) + ", ");
            }
            for (final ICitizenData builder : builders)
            {
                text.append("\n  stages done ").append(order.getStagesDone(builder.getId(), -1)).append(", progress ").append(hut.getProgress(builder) == null ? "-" :
                    hut.getProgress(builder).getA() + " " + hut.getProgress(builder).getB()).append(", ").append(ConstructionSupport.describeBuilder(hut, builder));
            }
            return text.toString();
        }

        private TestFlow finish(final TestFlow flow)
        {
            return flow.awaitUntil("work order done and removed", 40000, this::done, this::describe)
              .run("log the time", () -> org.slf4j.LoggerFactory.getLogger(TwoWorkersTests.class)
                .info("CREW: level {}, {} builder(s): {} ticks", hut.getBuildingLevel(), builders.size(), fixture.level().getGameTime() - start))
              .check("residence is level 1", () -> colony.getServerBuildingManager().getBuilding(target.getPosition()).getBuildingLevel() == 1, () -> "not")
              .check("world matches the blueprint", () -> ConstructionSupport.mismatches(fixture.level(), blueprint, target.getPosition(), 10).isEmpty(),
                () -> String.join("; ", ConstructionSupport.mismatches(fixture.level(), blueprint, target.getPosition(), 10)))
              .idle(100)
              .check("the hut is free again and wants nothing", () -> !hut.hasWorkOrder() && hut.getNeededResources().isEmpty() && nothingRequested(), this::describe);
        }

        private boolean nothingRequested()
        {
            return ConstructionSupport.openStackRequests(hut).isEmpty();
        }
    }

    private static int[] capacities(final IBuilding building, final int level)
    {
        building.setBuildingLevel(level);
        return building.getModulesByType(WorkerBuildingModule.class).stream().mapToInt(WorkerBuildingModule::getModuleMax).toArray();
    }

    /**
     * Every hut in the mod: no worker module with a single place at levels 4 and 5, apart from the mine, and still a single place below.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 1000, skyAccess = true)
    public void two01_capacities(final GameTestHelper helper)
    {
        final ColonyFixture fixture = ColonyFixture.create(helper);
        final List<String> wrong = new ArrayList<>();
        final List<String> doubled = new ArrayList<>();
        fixture.flow().run("check all huts", () -> {
              final IColony colony = fixture.createColony();
              for (final BuildingEntry entry : IMinecoloniesAPI.getInstance().getBuildingRegistry())
              {
                  final IBuilding building = entry.produceBuilding(fixture.abs(HUT), colony);
                  final int[] low = capacities(building, 1);
                  final int[] three = capacities(building, 3);
                  final int[] four = capacities(building, 4);
                  final int[] five = capacities(building, 5);
                  for (int i = 0; i < low.length; i++)
                  {
                      final String text = entry.getRegistryName().getPath() + ": " + low[i] + "/" + three[i] + "/" + four[i] + "/" + five[i];
                      if (building instanceof BuildingMiner ? four[i] != 1 || five[i] != 1 : low[i] == 1 && three[i] == 1 && (four[i] != 2 || five[i] != 2))
                      {
                          wrong.add(text);
                      }
                      if (three[i] == 1 && four[i] == 2)
                      {
                          doubled.add(entry.getRegistryName().getPath());
                      }
                  }
              }
              org.slf4j.LoggerFactory.getLogger(TwoWorkersTests.class).info("CREW: second worker from level 4: {}", doubled);
          })
          .check("the capacities", () -> wrong.isEmpty() && doubled.contains("builder"), wrong::toString)
          .succeed();
    }

    /**
     * Two builders of a level 4 hut with exactly the materials for the residence: both build, and nothing is missing or left to do.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void two02_buildTogether(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        crew.finish(crew.fixture.flow().run("set up", () -> crew.setUp(4, 2, true)))
          .check("both built", () -> crew.working.size() == 2, () -> "only " + crew.working)
          .succeed();
    }

    /**
     * One builder in the same hut, to compare the time with.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void two03_oneBuilder(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        crew.finish(crew.fixture.flow().run("set up", () -> crew.setUp(4, 1, true))).succeed();
    }

    /**
     * The lists of both builders add up to the list of one, also when one is hired or fired later. Cancelling the project clears both.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 16000, skyAccess = true)
    public void two04_materialsAreSplit(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        final Map<String, Integer> alone = new TreeMap<>();
        crew.fixture.flow()
          .run("set up", () -> crew.setUp(4, 1, false))
          .awaitUntil("the single builder's list is complete", 3000, () -> crew.order.isRequested(), crew::describe)
          .run("hire a second one", () -> {
              alone.putAll(crew.needed());
              crew.hire();
          })
          .awaitUntil("both lists together are the single builder's list", 4000, () -> crew.hasList(0) && crew.hasList(1) && crew.needed().equals(alone),
            () -> "alone " + alone + ", now " + crew.needed() + crew.describe())
          .idle(400)
          .check("the lists stay like that", () -> crew.needed().equals(alone), () -> "alone " + alone + ", now " + crew.needed())
          .check("one project", () -> !crew.order.isShared() && crew.order.isSplit(), crew::describe)
          .run("fire the first one", () -> crew.fire(0))
          .awaitUntil("the other one has the whole list", 4000, () -> crew.hut.getNeededResources(crew.builders.getFirst()).size() == alone.size() && crew.needed().equals(alone),
            () -> "alone " + alone + ", now " + crew.needed() + crew.describe())
          .run("hire again", crew::hire)
          .awaitUntil("both have a list again", 4000, () -> crew.hasList(0) && crew.hasList(1) && crew.needed().equals(alone), crew::describe)
          .run("cancel the project", () -> crew.colony.getWorkManager().removeWorkOrder(crew.order.getID()))
          .idle(100)
          .check("the hut is free", () -> !crew.hut.hasWorkOrder() && crew.needed().isEmpty() && crew.nothingRequested(), crew::describe)
          .succeed();
    }

    /**
     * The first builder is fired in the middle of the walls: the other one finishes the residence.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 62000, skyAccess = true)
    public void two05_firstBuilderFired(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        crew.finish(crew.fixture.flow()
            .run("set up", () -> crew.setUp(4, 2, true))
            .awaitUntil("some walls", 20000, crew::wallsUnderway, crew::describe)
            .run("fire", () -> {
                crew.fire(0);
                // What the fired one carried is gone.
                crew.fixture.fillBuilding(crew.hut, ConstructionSupport.materials(crew.fixture.level(), crew.blueprint, crew.target.getPosition()).toArray(ItemStack[]::new));
            }))
          .succeed();
    }

    /**
     * Save and load in the middle of the walls: both go on.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 62000, skyAccess = true)
    public void two06_saveAndReload(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        final int[] total = new int[1];
        crew.finish(crew.fixture.flow()
            .run("set up", () -> crew.setUp(5, 2, true))
            .awaitUntil("some walls", 20000, crew::wallsUnderway, crew::describe)
            .run("save and load", () -> {
                total[0] = crew.hut.getResourceTotal();
                crew.saveAndReload(helper);
                crew.working.clear();
            })
            .check("still has the project, and the same total", () -> crew.hut.hasWorkOrder() && crew.hut.getResourceTotal() == total[0] && total[0] > 0,
              () -> total[0] + " and " + crew.hut.getResourceTotal() + crew.describe()))
          .check("both went on", () -> crew.working.size() == 2, () -> "only " + crew.working)
          .succeed();
    }

    /**
     * One builder gets sick in the middle of the walls: the other one doesn't wait.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 62000, skyAccess = true)
    public void two07_oneIsSick(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        crew.finish(crew.fixture.flow()
            .run("set up", () -> crew.setUp(4, 2, true))
            .awaitUntil("some walls", 20000, crew::wallsUnderway, crew::describe)
            .run("infect one", () -> {
                CitizensServicesTests.infect(crew.builders.getFirst(), "minecolonies:influenza");
                crew.fixture.fillBuilding(crew.hut, ConstructionSupport.materials(crew.fixture.level(), crew.blueprint, crew.target.getPosition()).toArray(ItemStack[]::new));
            })
            .awaitUntil("the other one has it alone", 200, () -> crew.order.getWorkers().equals(List.of(crew.builders.get(1).getId())), crew::describe))
          .succeed();
    }

    /**
     * No materials but the creative supply: it looks after both builders.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void two08_creativeSupply(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        crew.fixture.flow().run("set up", () -> crew.setUp(4, 2, false))
          .awaitUntil("work order done and removed", 40000, () -> {
              if (crew.fixture.level().getGameTime() % 20 == 0)
              {
                  CreativeSupply.supply(crew.hut, false);
              }
              return crew.done();
          }, crew::describe)
          .check("world matches the blueprint", () -> ConstructionSupport.mismatches(crew.fixture.level(), crew.blueprint, crew.target.getPosition(), 10).isEmpty(),
            () -> String.join("; ", ConstructionSupport.mismatches(crew.fixture.level(), crew.blueprint, crew.target.getPosition(), 10)))
          .check("both built", () -> crew.working.size() == 2, () -> "only " + crew.working)
          .succeed();
    }

    /**
     * Two builders of one hut, and the builder of another hut helps by itself.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void two09_withHelperFromOtherHut(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        final BuildingBuilder[] other = new BuildingBuilder[1];
        crew.finish(crew.fixture.flow()
            .run("set up", () -> {
                crew.setUp(4, 2, true);
                other[0] = (BuildingBuilder) crew.fixture.placeBuilding(ModBuildings.builder.get(), 1, OTHER_HUT);
                crew.fixture.fillBuilding(other[0], ConstructionSupport.materials(crew.fixture.level(), crew.blueprint, crew.target.getPosition()).toArray(ItemStack[]::new));
                crew.fixture.fillBuilding(other[0], ConstructionSupport.builderKit());
            })
            .awaitUntil("claimed", 1000, () -> crew.hut.hasWorkOrder(), crew::describe)
            .run("hire", () -> crew.fixture.spawnCitizen(40, other[0], null))
            .awaitUntil("three work on it", 1500, () -> crew.order.getWorkers().size() == 3, crew::describe))
          .check("the other hut is free too", () -> !other[0].hasWorkOrder() && ConstructionSupport.openStackRequests(other[0]).isEmpty(), () -> "not")
          .succeed();
    }

    /**
     * Two projects one after the other: the second one is built by both as well.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 82000, skyAccess = true)
    public void two10_nextProject(final GameTestHelper helper)
    {
        final Crew crew = new Crew(helper);
        crew.finish(crew.fixture.flow()
            .run("set up", () -> {
                crew.setUp(4, 2, true);
                final IBuilding second = ConstructionSupport.placeHutForConstruction(crew.fixture, ModBuildings.home.get(), OTHER_HUT);
                crew.fixture.fillBuilding(crew.hut, ConstructionSupport.materials(crew.fixture.level(), crew.blueprint, second.getPosition()).toArray(ItemStack[]::new));
                crew.fixture.addWorkOrder(WorkOrderType.BUILD, second);
            })
            .awaitUntil("the first one is done", 40000, crew::done, crew::describe)
            .run("on to the second one", () -> {
                crew.target = crew.colony.getServerBuildingManager().getBuilding(crew.fixture.abs(OTHER_HUT));
                crew.order = crew.colony.getWorkManager().getWorkOrders().values().stream().map(IBuilderWorkOrder.class::cast).findFirst().orElseThrow();
                crew.working.clear();
            }))
          .check("both built", () -> crew.working.size() == 2, () -> "only " + crew.working)
          .succeed();
    }

    /**
     * FRM-01 with two farmers: the field goes through its whole cycle.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 26000, skyAccess = true)
    public void two11_farmers(final GameTestHelper helper)
    {
        FarmingGatheringTests.farmerFieldCycle(helper, ColonyFixture.create(helper).withColleagues(), new Block[] {Blocks.DIRT}, true);
    }

    /**
     * FRM-02 with two planters: one of them looks after the only field.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 44000, skyAccess = true)
    public void two12_planters(final GameTestHelper helper)
    {
        FarmingGatheringTests.plantationField(ColonyFixture.create(helper).withColleagues(), "sugar", Blocks.SUGAR_CANE, Items.SUGAR_CANE, 3, null);
    }

    /**
     * LOG-03 with two sawmill workers and two couriers: the planks for the sticks end up where the worker who makes the sticks finds them.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 8000, skyAccess = true)
    public void two13_craftingChain(final GameTestHelper helper)
    {
        LogisticsCraftingTests.craftingChain(ColonyFixture.create(helper).withColleagues());
    }

    /**
     * CIT-08 with two healers: only one of them takes care of the patient.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 6000, skyAccess = true)
    public void two14_healers(final GameTestHelper helper)
    {
        CitizensServicesTests.diseaseAndCure(ColonyFixture.create(helper).withColleagues());
    }

    /**
     * SRV-06 with two undertakers and one shovel: the one without a shovel leaves the grave to the other one.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 15000, skyAccess = true)
    public void two15_undertakers(final GameTestHelper helper)
    {
        CitizensServicesTests.revival(ColonyFixture.create(helper).withColleagues());
    }
}
