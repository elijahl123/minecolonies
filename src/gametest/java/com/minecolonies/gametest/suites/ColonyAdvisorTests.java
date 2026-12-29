package com.minecolonies.gametest.suites;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.core.colony.advice.Advice;
import com.minecolonies.core.colony.advice.Advice.Goal;
import com.minecolonies.core.colony.advice.ColonyAdvisor;
import com.minecolonies.core.colony.advice.ColonySituation;
import com.minecolonies.core.colony.advice.ColonySituation.Mood;
import com.minecolonies.core.colony.advice.ColonySituation.Site;
import com.minecolonies.core.network.messages.server.colony.OrderBuildingMessage;
import com.minecolonies.gametest.framework.ColonyFixture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.minecolonies.api.colony.buildings.ModBuildings.*;
import static com.minecolonies.api.util.constant.HappinessConstants.*;

/**
 * What the colony panel recommends to build next, and ordering it from there.
 */
public class ColonyAdvisorTests
{
    /**
     * A made-up town of 10 people that lacks nothing essential: happy, housed, employed and supplied.
     */
    private static final class Town
    {
        private int    citizens   = 10;
        private int    limit      = 20;
        private int    cap        = 25;
        private double happiness  = 7;
        private int    jobless    = 0;
        private int    homeless   = 0;
        private int    sick       = 0;
        private int    guards     = 6;
        private int    children   = 0;
        private int    pupils     = 0;
        private int    waiting    = 0;

        private final Map<String, Mood>    moods    = new HashMap<>(Map.of(
            SCHOOL, new Mood(1, 1), SECURITY, new Mood(1, 4), SOCIAL, new Mood(1, 2), MYSTICAL_SITE, new Mood(1, 1), FOOD, new Mood(1, 3),
            HOMELESSNESS, new Mood(1, 3), UNEMPLOYMENT, new Mood(1, 2), HEALTH, new Mood(1, 2)));
        private final List<Site>           sites    = new ArrayList<>();
        private final Map<String, Integer> requests = new HashMap<>();
        private final Map<String, Double>  output   = new HashMap<>();
        private final Set<String>          locked   = new HashSet<>();

        private Town()
        {
            for (final String type : List.of(BUILDER_ID, LUMBERJACK_ID, MINER_ID, FARMER_ID, COOK_ID, DELIVERYMAN_ID, SAWMILL_ID, SMELTERY_ID, STONE_MASON_ID,
                BLACKSMITH_ID, CHICKENHERDER_ID, UNIVERSITY_ID))
            {
                add(type, 2, 1, 1);
            }
            remove(BUILDER_ID);
            add(BUILDER_ID, 3, 1, 1);
            add(TAVERN_ID, 1, 0, 0);
            add(WAREHOUSE_ID, 2, 0, 0);
            add(TOWNHALL_ID, 3, 0, 0);
        }

        private Site add(final String type, final int level, final int staff, final int jobs)
        {
            return add(new Site(new BlockPos(sites.size(), 0, 0), type, level, 5, staff, jobs, 0, false, true));
        }

        private Site add(final Site site)
        {
            sites.add(site);
            return site;
        }

        private void remove(final String type)
        {
            sites.removeIf(site -> site.type().equals(type));
        }

        private List<Advice> advice()
        {
            return ColonyAdvisor.advise(new ColonySituation(citizens, limit, cap, happiness, jobless, homeless, sick, guards, children, pupils, moods, sites, waiting,
                requests, output, locked));
        }

        private Advice first()
        {
            return advice().getFirst();
        }

        private Advice about(final String type)
        {
            return advice().stream().filter(advice -> advice.type().equals(type)).findFirst().orElse(null);
        }
    }

    private static void check(final GameTestHelper helper, final String what, final boolean condition, final Object seen)
    {
        helper.assertTrue(condition, what + ". Seen: " + seen);
    }

    /**
     * A new colony needs a builder before anything else, then homes and raw materials.
     */
    @GameTest
    public void advice01_newColony(final GameTestHelper helper)
    {
        final Town town = new Town();
        town.sites.clear();
        town.add(TOWNHALL_ID, 1, 0, 0);
        town.citizens = 4;
        town.limit = 1;
        town.homeless = 4;
        town.jobless = 4;
        check(helper, "a builder comes first", town.first().type().equals(BUILDER_ID) && town.first().pos() == null, town.advice());

        town.add(BUILDER_ID, 1, 1, 1);
        town.jobless = 3;
        final List<String> next = town.advice().stream().limit(4).map(Advice::type).toList();
        check(helper, "then room and raw materials", next.containsAll(List.of(TAVERN_ID, LUMBERJACK_ID)) && !next.contains(BUILDER_ID), town.advice());

        // An empty colony, as the client sees it before the server has sent everything.
        check(helper, "nobody there", ColonyAdvisor.advise(new ColonySituation(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, Map.of(), List.of(), 0, Map.of(), Map.of(), Set.of()))
            .getFirst().type().equals(BUILDER_ID), "");
        helper.succeed();
    }

    /**
     * Growth: a full town needs homes, but only as long as research allows more people, and not twice.
     */
    @GameTest
    public void advice02_growth(final GameTestHelper helper)
    {
        final Town town = new Town();
        check(helper, "there is room, no home needed", town.about(HOME_ID) == null, town.advice());

        town.limit = town.citizens;
        check(helper, "a full town needs a new home", town.first().type().equals(HOME_ID) && town.first().goal() == Goal.GROWTH && town.first().pos() == null, town.advice());

        final Site home = town.add(new Site(new BlockPos(99, 0, 0), HOME_ID, 1, 5, 0, 0, 1, false, true));
        check(helper, "a low home is upgraded instead", home.pos().equals(town.first().pos()) && town.first().level() == 2, town.advice());

        town.sites.remove(home);
        town.add(new Site(home.pos(), HOME_ID, 0, 5, 0, 0, 0, false, true));
        check(helper, "a hut that is placed only has to be built", home.pos().equals(town.first().pos()) && town.first().level() == 1, town.advice());

        town.cap = town.citizens;
        check(helper, "no more homes than research allows people", town.about(HOME_ID) == null, town.advice());
        town.cap = 25;

        town.sites.removeLast();
        town.add(new Site(home.pos(), HOME_ID, 0, 5, 0, 0, 0, true, true));
        check(helper, "what is ordered isn't recommended", town.about(HOME_ID) == null, town.advice());
        helper.succeed();
    }

    /**
     * Happiness: what the citizens miss, with a gain that follows the formula of the game, and less urgent the happier they are.
     */
    @GameTest
    public void advice03_happiness(final GameTestHelper helper)
    {
        final Town town = new Town();
        town.guards = 0;
        final Advice guards = town.about(GUARD_TOWER_ID);
        // From 1 / (11 * 2/3) to 2 / (10 * 2/3), weight 4 of 18.
        final double expected = (2 / (10 * 2 / 3.0) - 1 / (11 * 2 / 3.0)) * 4 / 18 * 10;
        check(helper, "guards are missing", guards != null && guards.goal() == Goal.HAPPINESS && Math.abs(guards.happinessGain() - expected) < 1.0E-6, town.advice());

        town.happiness = 9;
        check(helper, "less urgent in a happy town", town.about(GUARD_TOWER_ID).score() < guards.score(), town.advice());
        town.happiness = 10;
        check(helper, "nothing to gain in a perfect one", town.about(GUARD_TOWER_ID) == null, town.advice());
        town.happiness = 5;

        town.children = 3;
        check(helper, "children need a school", town.about(SCHOOL_ID) != null, town.advice());
        town.pupils = 3;
        check(helper, "unless all go to one", town.about(SCHOOL_ID) == null, town.advice());

        town.sick = 4;
        check(helper, "the sick need a hospital", town.about(HOSPITAL_ID) != null, town.advice());

        town.moods.put(FOOD, new Mood(0.4, 3));
        check(helper, "better food needs a kitchen", town.about(KITCHEN_ID) != null && town.about(KITCHEN_ID).goal() == Goal.HAPPINESS, town.advice());
        helper.succeed();
    }

    /**
     * Resources: requests that wait and a poor harvest point to the building that solves it.
     */
    @GameTest
    public void advice04_resources(final GameTestHelper helper)
    {
        final Town town = new Town();
        town.requests.put(GLASSBLOWER_ID, 6);
        check(helper, "requests need somebody who supplies them", town.first().type().equals(GLASSBLOWER_ID) && town.first().goal() == Goal.RESOURCES, town.advice());
        town.requests.clear();

        town.output.put(FARMER_ID, 0.5);
        town.output.put(MINER_ID, 50.0);
        check(helper, "a poor harvest needs a better farm", town.first().type().equals(FARMER_ID) && town.first().level() == 3, town.advice());
        check(helper, "a good mine is no problem", town.about(MINER_ID) == null || town.about(MINER_ID).score() < 2, town.advice());

        town.output.clear();
        town.remove(FARMER_ID);
        town.add(FARMER_ID, 2, 0, 1);
        town.requests.put(FARMER_ID, 9);
        check(helper, "no second farm while the first has no farmer", town.about(FARMER_ID) == null || town.about(FARMER_ID).pos() != null, town.advice());
        helper.succeed();
    }

    /**
     * Only what can be built: within reach of the builders and of the research.
     */
    @GameTest
    public void advice05_possible(final GameTestHelper helper)
    {
        final Town town = new Town();
        town.output.put(FARMER_ID, 0.0);
        town.remove(BUILDER_ID);
        final Site hut = town.add(BUILDER_ID, 2, 1, 1);
        check(helper, "level 3 needs a better builder's hut first", hut.pos().equals(town.first().pos()) && town.first().reason().equals("builderlevel"), town.advice());
        check(helper, "nothing out of reach", town.advice().stream().allMatch(advice -> advice.level() <= 2 || advice.type().equals(BUILDER_ID)), town.advice());

        town.requests.put(GLASSBLOWER_ID, 3);
        final double open = town.about(GLASSBLOWER_ID).score();
        town.locked.add(GLASSBLOWER_ID);
        check(helper, "research is named and moves it down", town.about(GLASSBLOWER_ID).needsResearch() && town.about(GLASSBLOWER_ID).score() < open, town.advice());
        town.remove(UNIVERSITY_ID);
        check(helper, "no university: that one first", town.about(GLASSBLOWER_ID) == null && town.about(UNIVERSITY_ID) != null, town.advice());

        final List<String> types = town.advice().stream().map(Advice::type).toList();
        check(helper, "each type once", types.size() == new HashSet<>(types).size(), types);
        helper.succeed();
    }

    /**
     * The Build button: orders exactly the next level, once, and only for people who may.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 2000, skyAccess = true)
    public void advice06_order(final GameTestHelper helper)
    {
        final ColonyFixture fixture = ColonyFixture.create(helper);
        final IColony[] colony = new IColony[1];
        final IBuilding[] home = new IBuilding[1];
        fixture.flow()
            .run("set up", () -> {
                colony[0] = fixture.createColony();
                fixture.setMoveIn(false);
                fixture.spawnCitizen(10, fixture.placeBuilding(ModBuildings.builder.get(), 2, new BlockPos(16, ColonyFixture.GROUND_Y, 16)), null);
                home[0] = fixture.placeBuilding(ModBuildings.home.get(), 1, new BlockPos(48, ColonyFixture.GROUND_Y, 48));
                send(new OrderBuildingMessage(colony[0], home[0].getPosition(), 2), fixture.fakePlayer("Stranger", GameType.CREATIVE));
            })
            .check("a stranger is refused", () -> colony[0].getWorkManager().getWorkOrders().isEmpty(), () -> "ordered")
            .run("a level that isn't next", () -> send(new OrderBuildingMessage(colony[0], home[0].getPosition(), 3), fixture.owner()))
            .check("is ignored", () -> colony[0].getWorkManager().getWorkOrders().isEmpty(), () -> "ordered")
            .run("the owner, twice", () -> {
                send(new OrderBuildingMessage(colony[0], home[0].getPosition(), 2), fixture.owner());
                send(new OrderBuildingMessage(colony[0], home[0].getPosition(), 2), fixture.owner());
            })
            .check("one order for level 2", () -> colony[0].getWorkManager().getWorkOrders().size() == 1
                && colony[0].getWorkManager().getWorkOrders().values().iterator().next().getTargetLevel() == 2, () -> "" + colony[0].getWorkManager().getWorkOrders())
            .succeed();
    }

    private static void send(final OrderBuildingMessage message, final ServerPlayer player)
    {
        CreativeSupplyTests.send(message, OrderBuildingMessage.TYPE, player);
    }
}
