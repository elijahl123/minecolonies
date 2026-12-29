package com.minecolonies.core.client.gui.panel;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Image;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.entity.citizen.VisibleCitizenStatus;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import com.minecolonies.core.client.gui.citizen.MainWindowCitizen;
import com.minecolonies.core.client.gui.modules.IWindowModule;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.List;

import static com.minecolonies.api.util.constant.CitizenConstants.FULL_SATURATION;
import static com.minecolonies.api.util.constant.TranslationConstants.*;
import static com.minecolonies.core.client.gui.panel.WindowColonyPanel.*;

/**
 * Tab of the {@link WindowColonyPanel} with everyone who lives in the colony.
 */
class CitizensPage implements IWindowModule
{
    private final IColonyView   colony;
    private final ScrollingList list;

    private List<ICitizenDataView> citizens;

    CitizensPage(final AbstractWindowSkeleton window, final IColonyView colony)
    {
        this.colony = colony;
        onUpdate();

        window.registerButton("citizen", this::openCitizen);
        list = window.findPaneOfTypeByID("citizenlist", ScrollingList.class);
        list.setDataProvider(() -> citizens.size(), this::updateRow);
    }

    @Override
    public void onUpdate()
    {
        citizens = colony.getCitizens().values().stream()
            .sorted(Comparator.comparing((ICitizenDataView citizen) -> !citizen.hasBlockingInteractions()).thenComparing(ICitizenDataView::getName))
            .toList();
    }

    private void openCitizen(final Button button)
    {
        final int row = list.getListElementIndexByPane(button);
        if (row >= 0 && row < citizens.size())
        {
            new MainWindowCitizen(citizens.get(row)).openAsLayer();
        }
    }

    private void updateRow(final int index, final Pane row)
    {
        final ICitizenDataView citizen = citizens.get(index);
        final Text name = row.findPaneOfTypeByID("name", Text.class);
        name.setText(Component.literal(citizen.getName()));
        name.setColors(citizen.hasBlockingInteractions() ? RED : BLACK);

        row.findPaneOfTypeByID("job", Text.class).setText(citizen.isChild() ? Component.translatable(PANEL_CHILD) : citizen.getJobComponent());

        final Text health = row.findPaneOfTypeByID("health", Text.class);
        health.setText(Component.translatable(PANEL_CITIZEN_STATE, (int) Math.ceil(citizen.getHealth()), (int) (citizen.getSaturation() * 100 / FULL_SATURATION), oneDecimal(citizen.getHappiness())));
        health.setColors(moodColor(citizen.getHappiness()));
        PaneBuilders.tooltipBuilder().append(Component.translatable(PANEL_CITIZEN_STATE_TOOLTIP)).hoverPane(health).build();

        final Image status = row.findPaneOfTypeByID("status", Image.class);
        final VisibleCitizenStatus visibleStatus = citizen.getVisibleStatus();
        status.setVisible(visibleStatus != null);
        if (visibleStatus != null)
        {
            status.setImage(visibleStatus.getIcon(), false);
            PaneBuilders.tooltipBuilder().append(Component.translatable(visibleStatus.getTranslationKey())).hoverPane(status).build();
        }
        PaneBuilders.tooltipBuilder().append(Component.translatable(DETAILS)).hoverPane(row.findPaneByID("citizen")).build();
    }
}
