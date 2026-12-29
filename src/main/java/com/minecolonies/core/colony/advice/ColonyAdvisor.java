package com.minecolonies.core.colony.advice;

import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.core.colony.advice.Advice.Goal;
import com.minecolonies.core.colony.advice.Advice.TypeName;
import com.minecolonies.core.colony.advice.ColonySituation.Mood;
import com.minecolonies.core.colony.advice.ColonySituation.Site;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.minecolonies.api.util.constant.HappinessConstants.*;

/**
 * Finds out what to build next to make a town better.
 * <p>
 * Every possible project collects points for the three goals: happiness, growth and resources. One goal gives about 0 to 10 points for one
 * reason, and a project that helps with several things adds them up. The points for happiness come from the same formulas the citizens use
 * (see {@link com.minecolonies.core.entity.citizen.citizenhandlers.CitizenHappinessHandler}); the others are rules of thumb.
 */
public final class ColonyAdvisor
{
    /**
     * Points for what a colony can't do without.
     */
    private static final double ESSENTIAL = 40;

    /**
     * Highest number of points for one reason.
     */
    private static final double MAX_POINTS = 10;

    /**
     * Projects with fewer points aren't worth mentioning.
     */
    private static final double MIN_POINTS = 0.5;

    /**
     * Points for one point of happiness, as long as the citizens are {@link #UNHAPPY} or worse.
     */
    private static final double POINTS_PER_HAPPINESS = 20;

    /**
     * Below this overall happiness the happiness counts in full, above it less and less.
     */
    private static final double UNHAPPY = 6;

    /**
     * What is left of the points for a workplace nobody would work at, and for something that needs research first.
     */
    private static final double NOBODY_TO_WORK = 0.5;
    private static final double NEEDS_RESEARCH = 0.4;

    /**
     * From how many citizens on a town can spare somebody as a guard, and the time for a mystical site.
     */
    private static final int FIRST_GUARD         = 8;
    private static final int FIRST_MYSTICAL_SITE = 10;

    /**
     * How many people live in a tavern.
     */
    private static final int TAVERN_BEDS = 4;

    /**
     * Buildings every town needs at some point.
     *
     * @param type     the type of building.
     * @param citizens from how many citizens on.
     * @param points   how much it helps.
     * @param goal     with what.
     */
    private record Basic(String type, int citizens, double points, Goal goal) {}

    private static final List<Basic> BASICS = List.of(
        new Basic(ModBuildings.LUMBERJACK_ID, 0, 7, Goal.RESOURCES),
        new Basic(ModBuildings.MINER_ID, 0, 6.5, Goal.RESOURCES),
        new Basic(ModBuildings.TAVERN_ID, 0, 5, Goal.GROWTH),
        new Basic(ModBuildings.FARMER_ID, 4, 6, Goal.RESOURCES),
        new Basic(ModBuildings.COOK_ID, 4, 6, Goal.RESOURCES),
        new Basic(ModBuildings.WAREHOUSE_ID, 5, 5.5, Goal.RESOURCES),
        new Basic(ModBuildings.DELIVERYMAN_ID, 5, 5.4, Goal.RESOURCES),
        new Basic(ModBuildings.UNIVERSITY_ID, 8, 4, Goal.GROWTH),
        new Basic(ModBuildings.SAWMILL_ID, 8, 4, Goal.RESOURCES),
        new Basic(ModBuildings.SMELTERY_ID, 8, 3.5, Goal.RESOURCES),
        new Basic(ModBuildings.STONE_MASON_ID, 10, 3.5, Goal.RESOURCES),
        new Basic(ModBuildings.BLACKSMITH_ID, 10, 3, Goal.RESOURCES),
        new Basic(ModBuildings.CHICKENHERDER_ID, 10, 2, Goal.RESOURCES),
        new Basic(ModBuildings.KITCHEN_ID, 12, 3, Goal.RESOURCES),
        new Basic(ModBuildings.BAKERY_ID, 12, 2.5, Goal.RESOURCES),
        new Basic(ModBuildings.COWBOY_ID, 12, 2, Goal.RESOURCES),
        new Basic(ModBuildings.STONE_SMELTERY_ID, 12, 2, Goal.RESOURCES),
        new Basic(ModBuildings.FISHERMAN_ID, 14, 1.5, Goal.RESOURCES),
        new Basic(ModBuildings.SHEPHERD_ID, 14, 1.5, Goal.RESOURCES),
        new Basic(ModBuildings.COMPOSTER_ID, 14, 1.5, Goal.RESOURCES),
        new Basic(ModBuildings.CRUSHER_ID, 14, 1.5, Goal.RESOURCES),
        new Basic(ModBuildings.GLASSBLOWER_ID, 14, 1.5, Goal.RESOURCES),
        new Basic(ModBuildings.HOSPITAL_ID, 15, 2.5, Goal.GROWTH),
        new Basic(ModBuildings.LIBRARY_ID, 15, 1.5, Goal.GROWTH),
        new Basic(ModBuildings.FLETCHER_ID, 16, 1.5, Goal.RESOURCES),
        new Basic(ModBuildings.MECHANIC_ID, 16, 1.5, Goal.RESOURCES),
        new Basic(ModBuildings.PLANTATION_ID, 18, 1.2, Goal.RESOURCES),
        new Basic(ModBuildings.DYER_ID, 18, 1.2, Goal.RESOURCES),
        new Basic(ModBuildings.SIFTER_ID, 18, 1.2, Goal.RESOURCES));

    /**
     * For how many citizens one worker of these buildings is enough.
     */
    private static final Map<String, Integer> CITIZENS_PER_WORKER = Map.of(
        ModBuildings.BUILDER_ID, 10,
        ModBuildings.DELIVERYMAN_ID, 10,
        ModBuildings.FARMER_ID, 12,
        ModBuildings.LUMBERJACK_ID, 15,
        ModBuildings.MINER_ID, 15,
        ModBuildings.COOK_ID, 25);

    /**
     * How much a citizen needs per day of what these buildings bring in: trees, blocks and crops.
     */
    private static final Map<String, Double> NEEDED_OUTPUT = Map.of(
        ModBuildings.LUMBERJACK_ID, 0.5,
        ModBuildings.MINER_ID, 5.0,
        ModBuildings.FARMER_ID, 4.0);

    /**
     * Buildings that work without workers.
     */
    private static final Set<String> NO_WORKPLACE = Set.of(
        ModBuildings.HOME_ID, ModBuildings.TAVERN_ID, ModBuildings.TOWNHALL_ID, ModBuildings.MYSTICAL_SITE_ID, ModBuildings.WAREHOUSE_ID);

    /**
     * A project: a type of building, and the building if there is one already.
     */
    private record Project(String type, @Nullable BlockPos pos, int level) {}

    /**
     * What speaks for a project.
     */
    private static final class Case
    {
        private final Map<Goal, Double> points        = new EnumMap<>(Goal.class);
        private       double            happinessGain = 0;
        private       double            strongest     = 0;
        private       String            reason        = "";
        private       List<Object>      reasonArgs    = List.of();

        private void add(final Goal goal, final double amount, final String why, final Object... args)
        {
            points.merge(goal, amount, Double::sum);
            if (amount > strongest)
            {
                strongest = amount;
                reason = why;
                reasonArgs = List.of(args);
            }
        }

        private double total()
        {
            return points.values().stream().mapToDouble(Double::doubleValue).sum();
        }

        private Goal mainGoal()
        {
            return points.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        }
    }

    private final ColonySituation    colony;
    private final Map<Project, Case> cases = new LinkedHashMap<>();

    /**
     * All parts of the happiness together.
     */
    private final double moodWeight;

    /**
     * Whether there is already more work than people.
     */
    private final boolean shortOfWorkers;

    private ColonyAdvisor(final ColonySituation colony)
    {
        this.colony = colony;
        this.moodWeight = colony.moods().values().stream().mapToDouble(Mood::weight).sum();
        this.shortOfWorkers = colony.jobless() < vacancies();
    }

    /**
     * Find out what to build next.
     *
     * @param colony how the colony is doing.
     * @return the projects that help most, the best one first and each type of building at most once.
     */
    @NotNull
    public static List<Advice> advise(@NotNull final ColonySituation colony)
    {
        final ColonyAdvisor advisor = new ColonyAdvisor(colony);
        advisor.builders();
        advisor.basics();
        advisor.housing();
        advisor.food();
        advisor.health();
        advisor.school();
        advisor.security();
        advisor.mysticalSite();
        advisor.supplies();
        advisor.jobs();
        advisor.improvements();
        advisor.builderLevel();
        return advisor.ranking();
    }

    // ------------------------------------------------------------------ Goals

    /**
     * Without builders nothing gets built, and too few of them hold up everything else.
     */
    private void builders()
    {
        final long builders = colony.sites(ModBuildings.BUILDER_ID).count();
        if (builders == 0 || colony.sites(ModBuildings.BUILDER_ID).allMatch(site -> site.level() == 0))
        {
            build(Goal.GROWTH, ESSENTIAL, ModBuildings.BUILDER_ID, "nobuilder");
        }
        else if (colony.waitingOrders() > builders)
        {
            build(Goal.GROWTH, 2 + (double) colony.waitingOrders() / builders, ModBuildings.BUILDER_ID, "waitingprojects", colony.waitingOrders());
        }
    }

    /**
     * What a town of this size usually has, and enough of it.
     */
    private void basics()
    {
        for (final Basic basic : BASICS)
        {
            if (colony.citizens() >= basic.citizens() && colony.sites(basic.type()).noneMatch(site -> site.level() > 0))
            {
                build(basic.goal(), basic.points(), basic.type(), "missing");
            }
        }

        CITIZENS_PER_WORKER.forEach((type, enoughFor) -> {
            final int jobs = colony.sites(type).filter(site -> site.level() > 0).mapToInt(Site::jobs).sum();
            final double missing = (double) colony.citizens() / enoughFor - jobs;
            if (jobs > 0 && missing > 0)
            {
                build(type.equals(ModBuildings.BUILDER_ID) ? Goal.GROWTH : Goal.RESOURCES, 1.5 + 2 * missing, type, "toofew", jobs, colony.citizens());
            }
        });
    }

    /**
     * New settlers only come if there is room for them, and better homes make happier people.
     */
    private void housing()
    {
        final long underway = colony.sites(ModBuildings.HOME_ID).filter(Site::ordered).count();
        final long free = colony.citizenLimit() - colony.citizens() + underway;
        if (free <= 2 && colony.citizens() < colony.citizenCap() && colony.citizenLimit() < colony.citizenCap())
        {
            final double points = free <= 0 ? 8 : free == 1 ? 5 : 3;
            final String reason = free <= 0 ? "noroom" : "littleroom";
            if (colony.sites(ModBuildings.TAVERN_ID).noneMatch(site -> site.level() > 0))
            {
                build(Goal.GROWTH, points, ModBuildings.TAVERN_ID, reason);
            }
            lowest(ModBuildings.HOME_ID).ifPresent(home -> upgrade(Goal.GROWTH, points, home, reason));
            build(Goal.GROWTH, points * 0.8, ModBuildings.HOME_ID, reason);
        }
        else if (colony.citizens() >= colony.citizenCap()
                   && colony.sites(ModBuildings.UNIVERSITY_ID).noneMatch(site -> site.level() > 0))
        {
            build(Goal.GROWTH, 6, ModBuildings.UNIVERSITY_ID, "citizencap", colony.citizenCap());
        }

        // A home counts a third per level for everyone who lives in it.
        colony.sites(ModBuildings.HOME_ID)
            .filter(site -> site.canGrow() && site.residents() > 0)
            .max(Comparator.comparingInt(Site::residents).thenComparing(Comparator.comparingInt(Site::level).reversed()))
            .ifPresent(home -> upgradeForHappiness(home, HOMELESSNESS, home.residents() / 3.0, "betterhome", home.residents()));
        if (colony.homeless() > 0 && underway == 0 && colony.citizenLimit() <= colony.citizens())
        {
            // Who gets a home feels it, and everybody else too.
            buildForHappiness(ModBuildings.HOME_ID, gain(HOMELESSNESS, 1 / 3.0) + gain(SOCIAL, 1), "homeless", colony.homeless());
            if (colony.sites(ModBuildings.TAVERN_ID).noneMatch(site -> site.level() > 0))
            {
                final int housed = Math.min(TAVERN_BEDS, colony.homeless());
                buildForHappiness(ModBuildings.TAVERN_ID, gain(HOMELESSNESS, housed / 3.0) + gain(SOCIAL, housed), "homeless", colony.homeless());
            }
        }
    }

    /**
     * People without work are unhappy, and people who work in a building of a high level are happier.
     */
    private void jobs()
    {
        colony.sites().stream()
            .filter(site -> site.level() == 3 && site.staff() > 0 && site.canGrow())
            .forEach(site -> upgradeForHappiness(site, UNEMPLOYMENT, site.staff(), "betterjob"));

        final int withoutWork = colony.jobless() - vacancies();
        if (withoutWork > 0)
        {
            // Any workplace helps, so this speaks for all that are worth building anyway.
            final double happiness = gain(UNEMPLOYMENT, 0.5) + gain(SOCIAL, 1);
            for (final Map.Entry<Project, Case> entry : cases.entrySet())
            {
                if (entry.getKey().level() == 1 && !NO_WORKPLACE.contains(entry.getKey().type()))
                {
                    // The reason stays the one that sets it apart from the others.
                    entry.getValue().points.merge(Goal.GROWTH, Math.min(1.5, withoutWork), Double::sum);
                    entry.getValue().points.merge(Goal.HAPPINESS, points(happiness), Double::sum);
                    entry.getValue().happinessGain += happiness;
                }
            }
        }
    }

    /**
     * Citizens want different and good food, the more the better their homes are.
     */
    private void food()
    {
        final Mood mood = colony.moods().get(FOOD);
        if (mood == null || mood.factor() >= 1)
        {
            return;
        }
        // A better kitchen doesn't solve it all at once.
        final double gain = gain(FOOD, (1 - mood.factor()) * colony.citizens() / 2);
        for (final String type : List.of(ModBuildings.COOK_ID, ModBuildings.KITCHEN_ID, ModBuildings.BAKERY_ID))
        {
            if (colony.sites(type).noneMatch(site -> site.level() > 0))
            {
                buildForHappiness(type, gain, "food");
                return;
            }
        }
        lowest(ModBuildings.COOK_ID).ifPresent(site -> upgradeForHappiness(site, gain, "food"));
        lowest(ModBuildings.KITCHEN_ID).ifPresent(site -> upgradeForHappiness(site, gain, "food"));
    }

    /**
     * The sick are unhappy, and don't work.
     */
    private void health()
    {
        if (colony.sick() == 0)
        {
            return;
        }
        final double gain = gain(HEALTH, 0.5 * colony.sick()) + gain(SOCIAL, colony.sick());
        final int beds = colony.sites(ModBuildings.HOSPITAL_ID).mapToInt(Site::level).sum();
        if (beds == 0)
        {
            buildForHappiness(ModBuildings.HOSPITAL_ID, gain, "sick", colony.sick());
            build(Goal.GROWTH, Math.min(5, colony.sick()), ModBuildings.HOSPITAL_ID, "sick", colony.sick());
        }
        else if (colony.sick() > beds)
        {
            lowest(ModBuildings.HOSPITAL_ID).ifPresent(site -> upgradeForHappiness(site, gain / 2, "sick", colony.sick()));
        }
    }

    /**
     * Children want to go to school.
     */
    private void school()
    {
        final int waiting = colony.children() - colony.pupils();
        if (waiting <= 0)
        {
            return;
        }
        final int levels = colony.sites(ModBuildings.SCHOOL_ID).mapToInt(Site::level).sum();
        if (levels == 0)
        {
            buildForHappiness(ModBuildings.SCHOOL_ID, gain(SCHOOL, 2.0 * Math.min(2, waiting)), "school", waiting);
        }
        else if (levels * 2 <= colony.pupils())
        {
            lowest(ModBuildings.SCHOOL_ID).ifPresent(site -> upgradeForHappiness(site, SCHOOL, 2.0 * Math.min(2, waiting), "school", waiting));
        }
    }

    /**
     * Two guards for three others are enough for everybody to feel safe, up to twice as many make them feel even better.
     */
    private void security()
    {
        if (colony.citizens() < FIRST_GUARD)
        {
            return;
        }
        final int others = colony.citizens() - colony.guards();
        final double now = securityFactor(colony.guards(), others);
        final double then = securityFactor(colony.guards() + 1, Math.max(0, others - 1));
        buildForHappiness(ModBuildings.GUARD_TOWER_ID, gain(SECURITY, (then - now) * colony.citizens()), "security", colony.guards(), colony.citizens());
    }

    /**
     * As in {@link com.minecolonies.core.entity.citizen.citizenhandlers.CitizenHappinessHandler#getGuardFactor}.
     */
    private static double securityFactor(final int guards, final int others)
    {
        return Math.min((guards + 1) / ((others + 1) * 2 / 3.0), 2);
    }

    /**
     * Pleases everybody, but only from level 3 on.
     */
    private void mysticalSite()
    {
        final Optional<Site> best = colony.sites(ModBuildings.MYSTICAL_SITE_ID).max(Comparator.comparingInt(Site::level));
        final int level = best.map(Site::level).orElse(0);
        // The way to level 3 pays off at its end, so each step gets a share.
        final double gain = gain(MYSTICAL_SITE, (level < 3 ? 0.5 / 3 : 0.5) * colony.citizens());
        if (level == 0)
        {
            if (colony.citizens() >= FIRST_MYSTICAL_SITE)
            {
                buildForHappiness(ModBuildings.MYSTICAL_SITE_ID, gain, "mysticalsite");
            }
        }
        else
        {
            upgradeForHappiness(best.get(), gain, "mysticalsite");
        }
    }

    /**
     * What the town asks the player for, and what it doesn't bring in fast enough.
     */
    private void supplies()
    {
        colony.requests().forEach((type, count) -> {
            final double points = 3 + count;
            if (colony.sites(type).noneMatch(site -> site.level() > 0))
            {
                build(Goal.RESOURCES, points, type, "requests", count);
            }
            else
            {
                lowest(type).ifPresent(site -> upgrade(Goal.RESOURCES, points / 2, site, "requests", count));
            }
        });

        colony.output().forEach((type, perCitizen) -> {
            final double needed = NEEDED_OUTPUT.getOrDefault(type, 0.0);
            if (perCitizen < needed)
            {
                final double points = 2 + 4 * (1 - perCitizen / needed);
                lowest(type).ifPresent(site -> upgrade(Goal.RESOURCES, points, site, "output." + type, oneDecimal(perCitizen)));
                build(Goal.RESOURCES, points * 0.8, type, "output." + type, oneDecimal(perCitizen));
            }
        });
    }

    /**
     * Everything gets better with its level. Only matters if there is nothing more important.
     */
    private void improvements()
    {
        colony.sites().stream()
            .filter(site -> site.staff() > 0)
            .forEach(site -> upgrade(Goal.RESOURCES, 1.5, site, "improve"));
        final int citizens = colony.citizens();
        colony.sites(ModBuildings.TOWNHALL_ID).filter(site -> citizens >= 5 * site.level()).findFirst()
            .ifPresent(site -> upgrade(Goal.GROWTH, 2, site, "townhall"));
        colony.sites(ModBuildings.WAREHOUSE_ID).filter(site -> citizens >= 10 * site.level()).findFirst()
            .ifPresent(site -> upgrade(Goal.RESOURCES, 2, site, "warehouse"));
    }

    /**
     * Builders can't build higher than their own hut, except for the hut itself. What is out of reach speaks for a better hut instead.
     */
    private void builderLevel()
    {
        final int reach = colony.sites(ModBuildings.BUILDER_ID).filter(site -> site.staff() > 0).mapToInt(Site::level).max().orElse(0);
        if (reach == 0)
        {
            return;
        }

        Project wanted = null;
        double points = 0;
        for (final Map.Entry<Project, Case> entry : new ArrayList<>(cases.entrySet()))
        {
            final Project project = entry.getKey();
            // Builders with a hut of the highest level build everything.
            if (project.level() > reach && reach < 5 && !project.type().equals(ModBuildings.BUILDER_ID))
            {
                cases.remove(project);
                if (entry.getValue().total() > points)
                {
                    wanted = project;
                    points = entry.getValue().total();
                }
            }
        }
        if (wanted != null)
        {
            final Project project = wanted;
            final double share = points * 0.9;
            colony.sites(ModBuildings.BUILDER_ID)
                .filter(site -> site.level() == reach && site.staff() > 0)
                .findFirst()
                .ifPresent(site -> upgrade(Goal.GROWTH, share, site, "builderlevel", new TypeName(project.type()), project.level()));
        }
    }

    // ------------------------------------------------------------------ Projects

    private int vacancies()
    {
        return colony.sites().stream().filter(Site::hasVacancy).mapToInt(site -> site.jobs() - site.staff()).sum();
    }

    /**
     * The building of a type that is upgraded the easiest, or nothing if one of them already is.
     */
    private Optional<Site> lowest(final String type)
    {
        return colony.sites(type).anyMatch(Site::ordered)
                 ? Optional.empty()
                 : colony.sites(type).filter(Site::canGrow).min(Comparator.comparingInt(Site::level));
    }

    /**
     * By how much the overall happiness rises.
     *
     * @param modifier the part of the happiness that changes.
     * @param change   the change of its factor, all citizens added up.
     */
    private double gain(final String modifier, final double change)
    {
        final Mood mood = colony.moods().get(modifier);
        return mood == null || moodWeight <= 0 || colony.citizens() == 0
                 ? 0
                 : Math.min(MAX_HAPPINESS - colony.happiness(), change / colony.citizens() * mood.weight() / moodWeight * MAX_HAPPINESS);
    }

    private double points(final double happinessGain)
    {
        final double urgency = Math.clamp((MAX_HAPPINESS - colony.happiness()) / (MAX_HAPPINESS - UNHAPPY), 0, 1);
        return happinessGain * urgency * POINTS_PER_HAPPINESS;
    }

    private void buildForHappiness(final String type, final double gain, final String reason, final Object... args)
    {
        final Case found = build(Goal.HAPPINESS, points(gain), type, reason, args);
        if (found != null)
        {
            found.happinessGain += gain;
        }
    }

    private void upgradeForHappiness(final Site site, final String modifier, final double change, final String reason, final Object... args)
    {
        upgradeForHappiness(site, gain(modifier, change), reason, args);
    }

    private void upgradeForHappiness(final Site site, final double gain, final String reason, final Object... args)
    {
        final Case found = upgrade(Goal.HAPPINESS, points(gain), site, reason, args);
        if (found != null)
        {
            found.happinessGain += gain;
        }
    }

    /**
     * Something speaks for one more building of a type.
     */
    @Nullable
    private Case build(final Goal goal, final double amount, final String type, final String reason, final Object... args)
    {
        // Hiring comes first, and what is ordered is on its way.
        if (amount <= 0 || colony.sites(type).anyMatch(site -> site.hasVacancy() || site.level() == 0 && site.ordered()))
        {
            return null;
        }
        final double points = Math.min(amount, amount >= ESSENTIAL ? ESSENTIAL : MAX_POINTS)
                                * (shortOfWorkers && amount < ESSENTIAL && !NO_WORKPLACE.contains(type) ? NOBODY_TO_WORK : 1);
        // A hut that is placed but was never built only needs a work order.
        final BlockPos placed = colony.sites(type).filter(site -> site.level() == 0).map(Site::pos).findFirst().orElse(null);
        return add(new Project(type, placed, 1), goal, points, reason, args);
    }

    /**
     * Something speaks for the next level of a building.
     */
    @Nullable
    private Case upgrade(final Goal goal, final double amount, final Site site, final String reason, final Object... args)
    {
        if (amount <= 0 || !site.canGrow())
        {
            return null;
        }
        // Higher levels take more time and material.
        return add(new Project(site.type(), site.pos(), site.level() + 1), goal, Math.min(amount, MAX_POINTS) / (1 + 0.1 * site.level()), reason, args);
    }

    private Case add(final Project project, final Goal goal, final double points, final String reason, final Object... args)
    {
        final Case found = cases.computeIfAbsent(project, p -> new Case());
        found.add(goal, points, reason, args);
        return found;
    }

    private List<Advice> ranking()
    {
        final boolean canResearch = colony.sites(ModBuildings.UNIVERSITY_ID).anyMatch(site -> site.level() > 0);
        final Map<String, Advice> best = new HashMap<>();
        cases.forEach((project, reasons) -> {
            final boolean locked = project.level() == 1 && colony.locked().contains(project.type());
            final double score = reasons.total() * (locked ? NEEDS_RESEARCH : 1);
            // Without a university, that comes first.
            if (score >= MIN_POINTS && (!locked || canResearch))
            {
                best.merge(project.type(),
                    new Advice(project.type(), project.pos(), project.level(), reasons.mainGoal(), score, reasons.happinessGain, reasons.reason, reasons.reasonArgs, locked),
                    (one, other) -> one.score() >= other.score() ? one : other);
            }
        });
        return best.values().stream().sorted(Comparator.comparingDouble(Advice::score).reversed().thenComparing(Advice::type)).toList();
    }

    private static String oneDecimal(final double number)
    {
        return String.format(Locale.ROOT, "%.1f", number);
    }
}
