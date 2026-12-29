package com.minecolonies.core.client.gui.panel;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.workorders.IWorkOrder;
import com.minecolonies.api.colony.workorders.IWorkOrderView;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import com.minecolonies.core.client.gui.modules.IWindowModule;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.buildings.views.AbstractBuildingBuilderView;
import com.minecolonies.core.network.messages.server.colony.WorkOrderChangeMessage;
import net.minecraft.network.chat.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.minecolonies.api.util.constant.TranslationConstants.*;
import static com.minecolonies.core.client.gui.panel.WindowColonyPanel.*;

/**
 * Tab of the {@link WindowColonyPanel} with the work orders of the colony, most important first.
 */
class ProjectsPage implements IWindowModule
{
    private final IColonyView   colony;
    private final ScrollingList list;

    /**
     * Projects the player removed, until the server says so too.
     */
    private final Set<Integer> removed = new HashSet<>();

    private List<IWorkOrderView> orders;

    ProjectsPage(final AbstractWindowSkeleton window, final IColonyView colony)
    {
        this.colony = colony;
        onUpdate();

        window.registerButton("sooner", button -> move(button, -1));
        window.registerButton("later", button -> move(button, 1));
        window.registerButton("remove", this::remove);

        list = window.findPaneOfTypeByID("projectlist", ScrollingList.class);
        list.setDataProvider(() -> orders.size(), this::updateRow);
    }

    @Override
    public void onUpdate()
    {
        orders = colony.getWorkOrders().stream().filter(order -> !removed.contains(order.getID())).sorted(IWorkOrder.WORK_ORDER_COMPARATOR).toList();
    }

    /**
     * Put a project before the one above it or after the one below it.
     */
    private void move(final Button button, final int direction)
    {
        final int row = list.getListElementIndexByPane(button);
        final int other = row + direction;
        if (row < 0 || row >= orders.size() || other < 0 || other >= orders.size())
        {
            return;
        }

        final IWorkOrderView order = orders.get(row);
        order.setPriority(orders.get(other).getPriority() - direction);
        new WorkOrderChangeMessage(colony, order.getID(), false, order.getPriority()).sendToServer();
        onUpdate();
    }

    private void remove(final Button button)
    {
        final int row = list.getListElementIndexByPane(button);
        if (row >= 0 && row < orders.size())
        {
            final int id = orders.get(row).getID();
            removed.add(id);
            new WorkOrderChangeMessage(colony, id, true, 0).sendToServer();
            onUpdate();
        }
    }

    private void updateRow(final int index, final Pane row)
    {
        final IWorkOrderView order = orders.get(index);
        final Component name = oneLine(order.getDisplayName());
        final Text label = row.findPaneOfTypeByID("name", Text.class);
        label.setText(name);
        PaneBuilders.tooltipBuilder().append(name).hoverPane(label).build();

        final Text state = row.findPaneOfTypeByID("state", Text.class);
        if (colony.getClientBuildingManager().getBuilding(order.getClaimedBy()) instanceof final AbstractBuildingBuilderView hut && order.isClaimed())
        {
            final IWorkOrderView current = hut instanceof BuildingBuilder.View ? ColonySummary.projectOf(hut) : null;
            final Component worker = Component.literal(hut.getWorkerName() + (order.isShared() ? " +" + order.getHelpers().size() : ""));
            final boolean underway = current != null && current.getID() == order.getID();
            state.setText(underway
                ? Component.translatable(PANEL_BUILT_BY, worker, ColonySummary.resourcesOf(hut).getProgress())
                : Component.translatable(PANEL_ASSIGNED_TO, worker));
            state.setColors(underway ? GREEN : GRAY);
        }
        else
        {
            state.setText(Component.translatable(PANEL_UNCLAIMED));
            state.setColors(GRAY);
        }

        row.findPaneByID("sooner").setVisible(index > 0);
        row.findPaneByID("later").setVisible(index < orders.size() - 1);
        PaneBuilders.tooltipBuilder().append(Component.translatable(PANEL_REMOVE_TOOLTIP)).hoverPane(row.findPaneByID("remove")).build();
    }
}
