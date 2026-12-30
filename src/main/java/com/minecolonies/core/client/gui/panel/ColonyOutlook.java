package com.minecolonies.core.client.gui.panel;

import com.minecolonies.api.MinecoloniesAPIProxy;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.buildings.modules.IAssignmentModuleView;
import com.minecolonies.api.colony.buildings.registry.BuildingEntry;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.colony.jobs.ModJobs;
import com.minecolonies.api.colony.jobs.registry.JobEntry;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.Food;
import com.minecolonies.api.colony.requestsystem.requestable.Tool;
import com.minecolonies.api.entity.citizen.happiness.IHappinessModifier;
import com.minecolonies.api.items.ModTags;
import com.minecolonies.api.util.constant.CitizenConstants;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.api.util.constant.TagConstants;
import com.minecolonies.core.MineColonies;
import com.minecolonies.core.colony.advice.Advice;
import com.minecolonies.core.colony.advice.ColonyAdvisor;
import com.minecolonies.core.colony.advice.ColonySituation;
import com.minecolonies.core.colony.advice.ColonySituation.Mood;
import com.minecolonies.core.colony.advice.ColonySituation.Site;
import com.minecolonies.core.colony.buildings.moduleviews.CombinedHiringLimitModuleView;
import com.minecolonies.core.colony.buildings.moduleviews.LivingBuildingModuleView;
import com.minecolonies.core.colony.buildings.moduleviews.PupilBuildingModuleView;
import com.minecolonies.core.colony.buildings.moduleviews.WorkerBuildingModuleView;
import it.unimi.dsi.fastutil.ints.Int2IntLinkedOpenHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.minecolonies.api.research.util.ResearchConstants.CITIZEN_CAP;
import static com.minecolonies.api.util.constant.StatisticsConstants.*;
import static com.minecolonies.api.util.constant.TranslationConstants.*;

/**
 * Looks at a colony for the {@link ColonyAdvisor}, as far as the client knows it, and puts the advice into words.
 */
public final class ColonyOutlook
{
    /**
     * How many days back the production counts, and how many have to be known.
     */
    private static final int OUTPUT_DAYS     = 7;
    private static final int MIN_OUTPUT_DAYS = 3;

    /**
     * What to look for in the statistics of the colony, by the type of building it comes from.
     */
    private static final Map<String, List<String>> OUTPUT = Map.of(
        ModBuildings.LUMBERJACK_ID, List.of(TREE_CUT),
        ModBuildings.MINER_ID, List.of(BLOCKS_MINED, ORES_MINED),
        ModBuildings.FARMER_ID, List.of(CROPS_HARVESTED));

    /**
     * Where things come from.
     *
     * @param tag      the things.
     * @param excluded exceptions, may be null.
     * @param type     the type of building.
     */
    private record Source(TagKey<Item> tag, @Nullable TagKey<Item> excluded, String type) {}

    /**
     * The first match counts. What is gathered comes first, because the lists of the crafters are generous.
     */
    private static final List<Source> SOURCES = new ArrayList<>();

    static
    {
        gathered(ModBuildings.LUMBERJACK_ID, "minecraft:logs", "minecraft:saplings");
        gathered(ModBuildings.MINER_ID, "c:cobblestones", "c:ores", "c:raw_materials", "c:gravels", "c:sands", "minecraft:dirt", "minecraft:coals");
        gathered(ModBuildings.SMELTERY_ID, "c:ingots");
        gathered(ModBuildings.SHEPHERD_ID, "minecraft:wool");
        gathered(ModBuildings.COWBOY_ID, "c:leathers");
        gathered(ModBuildings.CHICKENHERDER_ID, "c:eggs", "c:feathers");
        gathered(ModBuildings.CONCRETE_ID, "c:concretes", "c:concrete_powders");
        gathered(ModBuildings.GLASSBLOWER_ID, "c:glass_blocks", "c:glass_panes");
        crafted(ModBuildings.MECHANIC_ID, TagConstants.CRAFTING_MECHANIC);
        crafted(ModBuildings.DYER_ID, TagConstants.CRAFTING_DYER);
        crafted(ModBuildings.SAWMILL_ID, TagConstants.CRAFTING_SAWMILL);
        crafted(ModBuildings.STONE_SMELTERY_ID, TagConstants.CRAFTING_STONE_SMELTERY);
        crafted(ModBuildings.STONE_MASON_ID, TagConstants.CRAFTING_STONEMASON);
        crafted(ModBuildings.FLETCHER_ID, TagConstants.CRAFTING_FLETCHER);
        crafted(ModBuildings.BLACKSMITH_ID, TagConstants.CRAFTING_BLACKSMITH);
        crafted(ModBuildings.BAKERY_ID, TagConstants.CRAFTING_BAKER);
        crafted(ModBuildings.PLANTATION_ID, TagConstants.CRAFTING_PLANTATION);
        crafted(ModBuildings.FARMER_ID, TagConstants.CRAFTING_FARMER);
    }

    private static void gathered(final String type, final String... tags)
    {
        for (final String tag : tags)
        {
            SOURCES.add(new Source(TagKey.create(Registries.ITEM, Identifier.parse(tag)), null, type));
        }
    }

    private static void crafted(final String type, final String crafter)
    {
        final TagKey<Item> products = ModTags.crafterProduct.get(crafter);
        if (products != null)
        {
            SOURCES.add(new Source(products, ModTags.crafterProductExclusions.get(crafter), type));
        }
    }

    private ColonyOutlook()
    {
    }

    /**
     * What to build next.
     *
     * @param colony the colony.
     * @return the advice, the best first.
     */
    public static List<Advice> advice(final IColonyView colony)
    {
        return ColonyAdvisor.advise(situation(colony));
    }

    /**
     * Take stock of a colony.
     */
    static ColonySituation situation(final IColonyView colony)
    {
        final Set<JobEntry> guardJobs =
            Set.of(ModJobs.knight.get(), ModJobs.archer.get(), ModJobs.druid.get(), ModJobs.huscarl.get(), ModJobs.marksman.get(), ModJobs.cavalry.get());
        final Collection<ICitizenDataView> citizens = colony.getCitizens().values();
        int jobless = 0;
        int homeless = 0;
        int sick = 0;
        int guards = 0;
        int children = 0;
        int pupils = 0;
        for (final ICitizenDataView citizen : citizens)
        {
            final boolean working = citizen.getJobView() != null;
            if (citizen.isChild())
            {
                children++;
                pupils += working ? 1 : 0;
            }
            else if (!working)
            {
                jobless++;
            }
            else if (guardJobs.contains(citizen.getJobView().getEntry()))
            {
                guards++;
            }
            homeless += citizen.getHomeBuilding() == null ? 1 : 0;
            sick += citizen.isSick() ? 1 : 0;
        }

        final List<Site> sites = colony.getClientBuildingManager().getBuildings().values().stream().map(building -> site(colony, building)).toList();
        return new ColonySituation(citizens.size(),
            colony.getCitizenCountLimit(),
            citizenCap(colony),
            colony.getOverallHappiness(),
            jobless,
            homeless,
            sick,
            guards,
            children,
            pupils,
            moods(citizens),
            sites,
            (int) colony.getWorkOrders().stream().filter(order -> !order.isClaimed()).count(),
            requests(colony),
            output(colony, citizens.size()),
            locked(colony));
    }

    private static Site site(final IColonyView colony, final IBuildingView building)
    {
        final Set<Integer> staff = new HashSet<>();
        int jobs = 0;
        int sharedJobs = 0;
        for (final IAssignmentModuleView module : building.getModuleViews(IAssignmentModuleView.class))
        {
            // Pupils don't work, and quarriers already count at the mine they belong to.
            if (!(module instanceof WorkerBuildingModuleView) || module instanceof PupilBuildingModuleView)
            {
                continue;
            }
            staff.addAll(module.getAssignedCitizens());
            if (module instanceof CombinedHiringLimitModuleView)
            {
                sharedJobs = Math.max(sharedJobs, module.getMaxInhabitants());
            }
            else
            {
                jobs += module.getMaxInhabitants();
            }
        }

        final String type = building.getBuildingType().getRegistryName().getPath();
        final LivingBuildingModuleView living = building.getModuleViewByType(LivingBuildingModuleView.class);
        final int level = building.getBuildingLevel();
        final IBuildingView parent = colony.getClientBuildingManager().getBuilding(building.getParent());
        final boolean parentAllows = parent == null || level < parent.getBuildingLevel() || parent.isBuildingMaxLevel();
        return new Site(building.getPosition(),
            type,
            level,
            building.getBuildingMaxLevel(),
            staff.size(),
            jobs + sharedJobs,
            living == null ? 0 : living.getAssignedCitizens().size(),
            building.hasWorkOrder(),
            parentAllows && isUnlocked(colony, building.getBuildingType(), level));
    }

    /**
     * Whether research allows more than a level, as the server checks it for an upgrade.
     */
    private static boolean isUnlocked(final IColonyView colony, final BuildingEntry type, final int level)
    {
        final Identifier research = colony.getResearchManager().getResearchEffectIdFrom(type.getBuildingBlock());
        return !MinecoloniesAPIProxy.getInstance().getGlobalResearchTree().hasResearchEffect(research)
                 || colony.getResearchManager().getResearchEffects().getEffectStrength(research) > level;
    }

    private static Set<String> locked(final IColonyView colony)
    {
        final Set<String> locked = new HashSet<>();
        for (final BuildingEntry type : MinecoloniesAPIProxy.getInstance().getBuildingRegistry())
        {
            if (!isUnlocked(colony, type, 0))
            {
                locked.add(type.getRegistryName().getPath());
            }
        }
        return locked;
    }

    private static int citizenCap(final IColonyView colony)
    {
        final int configured = MineColonies.getConfig().getServer().maxCitizenPerColony.get();
        return MinecoloniesAPIProxy.getInstance().getGlobalResearchTree().hasResearchEffect(CITIZEN_CAP)
                 ? Math.min(configured,
            Math.max(CitizenConstants.CITIZEN_LIMIT_DEFAULT, (int) colony.getResearchManager().getResearchEffects().getEffectStrength(CITIZEN_CAP)))
                 : configured;
    }

    private static Map<String, Mood> moods(final Collection<ICitizenDataView> citizens)
    {
        final Map<String, Mood> moods = new HashMap<>();
        for (final ICitizenDataView citizen : citizens)
        {
            for (final String id : citizen.getHappinessHandler().getModifiers())
            {
                final IHappinessModifier modifier = citizen.getHappinessHandler().getModifier(id);
                moods.merge(id,
                    new Mood(modifier.getFactor(null) / citizens.size(), modifier.getWeight() / citizens.size()),
                    (one, other) -> new Mood(one.factor() + other.factor(), one.weight() + other.weight()));
            }
        }
        return moods;
    }

    /**
     * What waits for the player, by where it could come from instead.
     */
    private static Map<String, Integer> requests(final IColonyView colony)
    {
        final Map<String, Integer> requests = new HashMap<>();
        for (final IRequest<?> request : ColonyRequests.waiting(colony, true))
        {
            final String type = sourceOf(request);
            if (type != null)
            {
                requests.merge(type, 1, Integer::sum);
            }
        }
        return requests;
    }

    @Nullable
    private static String sourceOf(final IRequest<?> request)
    {
        if (request.getRequest() instanceof Tool)
        {
            return ModBuildings.BLACKSMITH_ID;
        }
        if (request.getRequest() instanceof Food)
        {
            return ModBuildings.KITCHEN_ID;
        }
        final List<ItemStack> stacks = request.getDisplayStacks();
        if (stacks.isEmpty())
        {
            return null;
        }
        final ItemStack stack = stacks.getFirst();
        return SOURCES.stream()
            .filter(source -> stack.is(source.tag()) && (source.excluded() == null || !stack.is(source.excluded())))
            .map(Source::type)
            .findFirst()
            .orElse(null);
    }

    /**
     * What the town brought in over the last days, today not included.
     */
    private static Map<String, Double> output(final IColonyView colony, final int citizens)
    {
        final Map<String, Double> output = new HashMap<>();
        final int today = colony.getDay();
        OUTPUT.forEach((type, statistics) -> {
            int first = today;
            for (final Map.Entry<String, Int2IntLinkedOpenHashMap> entry : colony.getStatisticsManager().getStatEntries())
            {
                if (statistics.contains(entry.getKey()))
                {
                    first = Math.min(first, entry.getValue().keySet().intStream().min().orElse(today));
                }
            }
            final int from = Math.max(first, today - OUTPUT_DAYS);
            final int days = today - from;
            if (days >= MIN_OUTPUT_DAYS && citizens > 0)
            {
                final int total = statistics.stream().mapToInt(id -> colony.getStatisticsManager().getStatsInPeriod(id, from, today - 1)).sum();
                output.put(type, (double) total / days / citizens);
            }
        });
        return output;
    }

    // ------------------------------------------------------------------ Words

    /**
     * What to build, in a few words.
     */
    public static Component describe(final Advice advice)
    {
        return advice.level() > 1
                 ? Component.translatable(PANEL_ADVICE_LEVEL, typeName(advice.type()), advice.level())
                 : Component.translatable(PANEL_ADVICE_NEW, typeName(advice.type()));
    }

    /**
     * Why to build it.
     */
    public static Component reason(final Advice advice)
    {
        return Component.translatable(PANEL_ADVICE_REASON + advice.reason(),
            advice.reasonArgs().stream().map(arg -> arg instanceof final Advice.TypeName name ? typeName(name.type()) : arg).toArray());
    }

    /**
     * What the building is there for.
     */
    public static Component purpose(final Advice advice)
    {
        return Component.translatable(entry(advice.type()).getTranslationKey() + ".desc");
    }

    private static Component typeName(final String type)
    {
        return Component.translatable(entry(type).getTranslationKey());
    }

    private static BuildingEntry entry(final String type)
    {
        return MinecoloniesAPIProxy.getInstance().getBuildingRegistry().getValue(Identifier.fromNamespaceAndPath(Constants.MOD_ID, type));
    }
}
