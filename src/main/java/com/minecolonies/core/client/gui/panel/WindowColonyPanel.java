package com.minecolonies.core.client.gui.panel;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.ldtteam.blockui.views.SwitchView;
import com.minecolonies.api.client.ModKeyMappings;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.modules.settings.ISettingKey;
import com.minecolonies.api.colony.interactionhandling.IInteractionResponseHandler;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.MineColonies;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import com.minecolonies.core.client.gui.WindowInteraction;
import com.minecolonies.core.client.gui.townhall.WindowTownHallNameEntry;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import com.ldtteam.shim.neoforge.common.ModConfigSpec.BooleanValue;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.minecolonies.api.util.constant.TranslationConstants.*;
import static com.minecolonies.api.util.constant.WindowConstants.OFF;
import static com.minecolonies.api.util.constant.WindowConstants.ON;

/**
 * The colony at a glance and at hand, at the top left of the screen: what goes on, what to build next, the builders and their materials, the projects, the requests,
 * the citizens and the settings. Everything in here works from anywhere in the colony.
 */
public class WindowColonyPanel extends AbstractWindowSkeleton
{
    /**
     * Text colors.
     */
    static final int BLACK = 0xFF000000;
    static final int GRAY  = 0xFF555555;
    static final int GREEN = 0xFF1E7B1E;
    static final int RED   = 0xFFB01010;
    static final int AMBER = 0xFF9A5B00;

    /**
     * Distance to the corner of the screen, if there is room for one.
     */
    private static final int SCREEN_MARGIN = 2;

    /**
     * Where the ribbons of the tabs are, and how far the one of the open tab sticks out.
     */
    private static final int TAB_X        = 178;
    private static final int TAB_SELECTED = 6;
    private static final int TAB_ICON_X   = 11;

    /**
     * The tabs, also the ids of their pages.
     */
    public enum Tab
    {
        OVERVIEW,
        ADVICE,
        BUILDERS,
        PROJECTS,
        REQUESTS,
        CITIZENS,
        SETTINGS;

        private String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * The settings of the colony by the id of their row.
     */
    private static final Map<String, ISettingKey<BoolSetting>> SETTINGS = Map.of(
        "setmovein", BuildingTownHall.MOVE_IN,
        "setjob", BuildingTownHall.AUTO_HIRING_MODE,
        "sethousing", BuildingTownHall.AUTO_HOUSING_MODE,
        "setentermessages", BuildingTownHall.ENTER_LEAVE_MESSAGES,
        "settape", BuildingTownHall.CONSTRUCTION_TAPE,
        "setcreativesupply", BuildingTownHall.CREATIVE_SUPPLY);

    /**
     * The tab the panel was closed with.
     */
    private static Tab lastTab = Tab.OVERVIEW;

    /**
     * One line of the overview.
     */
    private record Stat(Component label, Component value, int color) {}

    private final IColonyView colony;

    /**
     * What the overview shows, renewed once a second.
     */
    private ColonySummary summary;
    private final List<Stat> stats = new ArrayList<>();

    private final ScrollingList attentionList;
    private       int           ticks = 0;

    /**
     * Create the panel.
     *
     * @param colony the colony to show.
     */
    public WindowColonyPanel(final IColonyView colony)
    {
        super(Identifier.fromNamespaceAndPath(Constants.MOD_ID, "gui/panel/windowcolonypanel.xml"));
        this.colony = colony;
        this.summary = ColonySummary.of(colony);

        for (final Tab tab : Tab.values())
        {
            registerButton("open" + tab.id(), () -> openTab(tab));
            registerButton("icon" + tab.id(), () -> openTab(tab));
            final Component title = Component.translatable(PANEL_TAB + tab.id());
            PaneBuilders.tooltipBuilder().append(title).hoverPane(findPaneByID("icon" + tab.id())).build();
            PaneBuilders.tooltipBuilder().append(title).hoverPane(findPaneByID("open" + tab.id())).build();
        }

        registerModule(AdvicePage::new, colony);
        registerModule(BuildersPage::new, colony);
        registerModule(ProjectsPage::new, colony);
        registerModule(RequestsPage::new, colony);
        registerModule(CitizensPage::new, colony);

        registerButton("rename", () -> new WindowTownHallNameEntry(colony, this::open).open());
        registerButton("summary", this::toggleSummary);
        PaneBuilders.tooltipBuilder()
            .append(Component.translatable("minecolonies.config.colonypanel.comment"))
            .hoverPane(findPaneByID("summary"))
            .build();
        PaneBuilders.tooltipBuilder()
            .append(Component.translatable("com.minecolonies.coremod.gui.townhall.rename.title"))
            .hoverPane(findPaneByID("rename"))
            .build();

        final ScrollingList statList = findPaneOfTypeByID("stats", ScrollingList.class);
        statList.setDataProvider(stats::size, (index, row) -> {
            final Stat stat = stats.get(index);
            row.findPaneOfTypeByID("label", Text.class).setText(stat.label());
            final Text value = row.findPaneOfTypeByID("value", Text.class);
            value.setText(stat.value());
            value.setColors(stat.color());
        });

        attentionList = findPaneOfTypeByID("attention", ScrollingList.class);
        attentionList.setDataProvider(() -> summary.attention().size(), (index, row) -> {
            final ICitizenDataView citizen = summary.attention().get(index);
            final Text name = row.findPaneOfTypeByID("name", Text.class);
            name.setText(Component.literal(citizen.getName()));
            final List<IInteractionResponseHandler> interactions = citizen.getOrderedInteractions();
            if (!interactions.isEmpty())
            {
                PaneBuilders.tooltipBuilder().append(interactions.getFirst().getInquiry(mc.player)).hoverPane(name).build();
            }
        });
        registerButton("talk", this::talk);

        refresh();
        openTab(lastTab);
    }

    @Override
    public double getScreenX(final double freeSpace, final double renderScale)
    {
        return Math.clamp(freeSpace, 0, SCREEN_MARGIN * renderScale);
    }

    @Override
    public double getScreenY(final double freeSpace, final double renderScale)
    {
        return Math.clamp(freeSpace, 0, SCREEN_MARGIN * renderScale);
    }

    @Override
    public boolean onUnhandledKeyTyped(final KeyEvent event)
    {
        if (ModKeyMappings.OPEN_COLONY_PANEL.get().matches(event))
        {
            close();
            return true;
        }
        return super.onUnhandledKeyTyped(event);
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        if (++ticks >= 20)
        {
            ticks = 0;
            refresh();
        }
        renderSettings();
    }

    /**
     * Show a tab.
     *
     * @param selected the tab.
     */
    public void openTab(final Tab selected)
    {
        lastTab = selected;
        findPaneOfTypeByID("tabs", SwitchView.class).setView(selected.id());
        for (final Tab tab : Tab.values())
        {
            final int x = TAB_X + (tab == selected ? TAB_SELECTED : 0);
            final Pane ribbon = findPaneByID("open" + tab.id());
            ribbon.setPosition(x, ribbon.getY());
            final Pane icon = findPaneByID("icon" + tab.id());
            icon.setPosition(x + TAB_ICON_X, icon.getY());
        }
    }

    /**
     * Start with the first tab again the next time.
     */
    static void forgetTab()
    {
        lastTab = Tab.OVERVIEW;
    }

    /**
     * Look at the colony again.
     */
    private void refresh()
    {
        summary = ColonySummary.of(colony);
        findPaneOfTypeByID("colonyname", Text.class).setText(Component.literal(summary.name()));

        stats.clear();
        stat("citizens", Component.translatable(PANEL_OF, summary.citizens(), summary.citizenLimit()), BLACK);
        stat("happiness", Component.translatable(PANEL_OF, oneDecimal(summary.happiness()), ColonySummary.MAX_HAPPINESS), moodColor(summary.happiness()));
        stat("jobless", summary.jobless(), summary.jobless() > 0 ? AMBER : BLACK);
        stat("children", summary.children(), BLACK);
        stat("sick", summary.sick(), summary.sick() > 0 ? RED : BLACK);
        stat("builders", Component.translatable(PANEL_OF, summary.buildersAtWork(), summary.builders().size()), BLACK);
        stat("projects", summary.projects().size(), BLACK);
        stat("queued", summary.queued(), BLACK);
        stat("requests", summary.requests(), summary.requests() > 0 ? AMBER : GREEN);
        stat("buildings", summary.buildings(), BLACK);
        stat("day", summary.day(), BLACK);
        stat("raid", Component.translatable(summary.raid() ? PANEL_RAID : PANEL_PEACE), summary.raid() ? RED : GREEN);
    }

    private void stat(final String key, final int value, final int color)
    {
        stat(key, Component.literal(Integer.toString(value)), color);
    }

    private void stat(final String key, final Component value, final int color)
    {
        stats.add(new Stat(Component.translatable(PANEL_STAT + key), value, color));
    }

    /**
     * Color for a happiness out of 10.
     */
    static int moodColor(final double happiness)
    {
        return happiness >= 7 ? GREEN : happiness >= 5 ? AMBER : RED;
    }

    /**
     * Answer a citizen who waits for the player.
     */
    private void talk(final Button button)
    {
        final int row = attentionList.getListElementIndexByPane(button);
        if (row >= 0 && row < summary.attention().size())
        {
            new WindowInteraction(summary.attention().get(row)).open();
        }
    }

    /**
     * Bring the buttons of the settings up to date.
     */
    private void renderSettings()
    {
        SETTINGS.forEach((id, key) -> {
            final BoolSetting setting = colony.getSettings().getSetting(key);
            if (setting != null)
            {
                final Pane row = findPaneByID(id);
                setting.setupHandler(key, row, colony.getSettings(), null, this);
                setting.render(key, row, colony.getSettings(), null, this);
            }
        });
        findPaneOfTypeByID("summary", Button.class).setText(Component.translatable(MineColonies.getConfig().getClient().colonypanel.get() ? ON : OFF));
    }

    /**
     * Show or hide the summary on the screen.
     */
    private void toggleSummary()
    {
        final BooleanValue value = MineColonies.getConfig().getClient().colonypanel;
        value.set(!value.get());
        value.save();
        ColonyPanelHud.refresh();
        renderSettings();
    }

    /**
     * A name that may have line breaks, on one line.
     */
    static Component oneLine(final Component text)
    {
        return Component.literal(text.getString().replace("\n", " "));
    }

    /**
     * A number with one digit after the point.
     */
    static String oneDecimal(final double number)
    {
        return String.format(Locale.ROOT, "%.1f", number);
    }
}
