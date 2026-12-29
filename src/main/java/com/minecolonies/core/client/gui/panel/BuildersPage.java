package com.minecolonies.core.client.gui.panel;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.workorders.IWorkOrderView;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import com.minecolonies.core.client.gui.modules.IWindowModule;
import com.minecolonies.core.colony.buildings.modules.settings.BoolSetting;
import com.minecolonies.core.colony.buildings.modules.settings.StringSetting;
import com.minecolonies.core.colony.buildings.moduleviews.BuildingResourcesModuleView;
import com.minecolonies.core.colony.buildings.moduleviews.SettingsModuleView;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import com.minecolonies.core.network.messages.server.colony.SupplyBuildersMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

import static com.minecolonies.api.util.constant.TranslationConstants.*;
import static com.minecolonies.api.util.constant.WindowConstants.OFF;
import static com.minecolonies.api.util.constant.WindowConstants.ON;
import static com.minecolonies.core.client.gui.panel.WindowColonyPanel.*;

/**
 * Tab of the {@link WindowColonyPanel} with the builders: what they do, how they pick their work, and their materials.
 */
class BuildersPage implements IWindowModule
{
    private final IColonyView   colony;
    private final ScrollingList list;
    private final Button        supplyAll;
    private final Button        autoSupply;
    private final Text          autoSupplyLabel;

    private List<BuildingBuilder.View> huts;

    BuildersPage(final AbstractWindowSkeleton window, final IColonyView colony)
    {
        this.colony = colony;
        this.huts = ColonySummary.builderHuts(colony);

        window.registerButton("supplyall", () -> new SupplyBuildersMessage(colony, BlockPos.ZERO).sendToServer());
        window.registerButton("autosupply", () -> colony.getSettings().trigger(BuildingTownHall.CREATIVE_SUPPLY));
        window.registerButton("supply", button -> withHut(button, hut -> new SupplyBuildersMessage(colony, hut.getPosition()).sendToServer()));
        window.registerButton("mode", button -> withHut(button, hut -> hut.getModuleViewByType(SettingsModuleView.class).trigger(BuildingBuilder.MODE)));
        window.registerButton("help", button -> withHut(button, hut -> hut.getModuleViewByType(SettingsModuleView.class).trigger(BuildingBuilder.HELP_BUILDERS)));

        supplyAll = window.findPaneOfTypeByID("supplyall", Button.class);
        autoSupply = window.findPaneOfTypeByID("autosupply", Button.class);
        autoSupplyLabel = window.findPaneOfTypeByID("autosupplylabel", Text.class);
        list = window.findPaneOfTypeByID("builderlist", ScrollingList.class);
        updateToolbar();
        list.setDataProvider(() -> huts.size(), this::updateRow);
    }

    private void withHut(final Button button, final Consumer<BuildingBuilder.View> action)
    {
        final int row = list.getListElementIndexByPane(button);
        if (row >= 0 && row < huts.size())
        {
            action.accept(huts.get(row));
        }
    }

    @Override
    public void onUpdate()
    {
        huts = ColonySummary.builderHuts(colony);
        updateToolbar();
    }

    private static boolean isCreative()
    {
        return Minecraft.getInstance().player.isCreative();
    }

    /**
     * The buttons for all builders at once.
     */
    private void updateToolbar()
    {
        final boolean creative = isCreative();
        supplyAll.setEnabled(creative && huts.stream().anyMatch(hut -> !hut.getAllAssignedCitizens().isEmpty()));
        tooltip(supplyAll, creative ? PANEL_SUPPLY_ALL_TOOLTIP : PANEL_CREATIVE_ONLY);

        final BoolSetting setting = colony.getSettings().getSetting(BuildingTownHall.CREATIVE_SUPPLY);
        final boolean on = setting != null && setting.getValue();
        // In survival mode it can still be turned off.
        autoSupply.setEnabled(setting != null && (creative || on));
        autoSupply.setText(Component.translatable(on ? ON : OFF));
        final boolean paused = on && !creative;
        autoSupplyLabel.setText(Component.translatable(paused ? PANEL_PAUSED : PANEL_AUTO_SUPPLY));
        autoSupplyLabel.setColors(paused ? AMBER : BLACK);
        tooltip(autoSupply, paused ? PANEL_PAUSED_TOOLTIP : creative ? PANEL_AUTO_SUPPLY_TOOLTIP : PANEL_CREATIVE_ONLY);
    }

    private void updateRow(final int index, final Pane row)
    {
        final BuildingBuilder.View hut = huts.get(index);
        final boolean hired = !hut.getAllAssignedCitizens().isEmpty();
        final Text worker = row.findPaneOfTypeByID("worker", Text.class);
        worker.setText(hired ? Component.literal(hut.getWorkerName()) : Component.translatable(PANEL_NOT_HIRED));
        worker.setColors(hired ? BLACK : GRAY);
        row.findPaneOfTypeByID("level", Text.class).setText(Component.translatable(PANEL_LEVEL, hut.getBuildingLevel()));

        final IWorkOrderView order = ColonySummary.projectOf(hut);
        final Text project = row.findPaneOfTypeByID("project", Text.class);
        final Text progress = row.findPaneOfTypeByID("progress", Text.class);
        if (order == null)
        {
            project.setText(Component.translatable(PANEL_NO_PROJECT));
            project.setColors(GRAY);
            project.setHoverPane(null);
            progress.clearText();
            progress.setHoverPane(null);
        }
        else
        {
            final boolean leads = order.getClaimedBy().equals(hut.getPosition());
            final Component name = oneLine(order.getDisplayName());
            project.setText(leads ? name : Component.translatable(PANEL_HELPS_WITH, name));
            project.setColors(BLACK);
            PaneBuilders.tooltipBuilder().append(name).hoverPane(project).build();

            final BuildingResourcesModuleView resources = ColonySummary.resourcesOf(hut);
            final int supplied = ColonySummary.suppliedPercent(hut);
            progress.setText(Component.translatable(PANEL_PROGRESS, resources.getProgress(), supplied));
            progress.setColors(supplied >= 100 ? GREEN : supplied > 0 ? AMBER : RED);
            PaneBuilders.tooltipBuilder()
                .append(Component.translatable("com.minecolonies.coremod.gui.progress.step", resources.getCurrentStage(), resources.getTotalStages()))
                .hoverPane(progress)
                .build();
        }

        final Button supply = row.findPaneOfTypeByID("supply", Button.class);
        supply.setEnabled(hired && isCreative());
        tooltip(supply, !isCreative() ? PANEL_CREATIVE_ONLY : hired ? PANEL_SUPPLY_TOOLTIP : PANEL_NOT_HIRED);

        final SettingsModuleView settings = hut.getModuleViewByType(SettingsModuleView.class);
        final StringSetting modeSetting = settings.getSetting(BuildingBuilder.MODE);
        final boolean manual = modeSetting != null && modeSetting.getValue().equals(BuildingBuilder.MANUAL_SETTING);
        final Button mode = row.findPaneOfTypeByID("mode", Button.class);
        mode.setText(Component.translatable(manual ? PANEL_MODE_MANUAL : PANEL_MODE_AUTO));
        tooltip(mode, manual ? PANEL_MODE_MANUAL_TOOLTIP : PANEL_MODE_AUTO_TOOLTIP);

        final BoolSetting helpSetting = settings.getSetting(BuildingBuilder.HELP_BUILDERS);
        final boolean helps = helpSetting != null && helpSetting.getValue();
        final Button help = row.findPaneOfTypeByID("help", Button.class);
        help.setEnabled(!manual && helpSetting != null);
        help.setText(Component.translatable(helps ? PANEL_HELPS : PANEL_ALONE));
        tooltip(help, manual ? PANEL_HELP_NOT_MANUAL : helps ? PANEL_HELPS_TOOLTIP : PANEL_ALONE_TOOLTIP);
    }

    private static void tooltip(final Pane pane, final String key)
    {
        PaneBuilders.tooltipBuilder().append(Component.translatable(key)).hoverPane(pane).build();
    }
}
