package com.minecolonies.core.client.gui.panel;

import com.ldtteam.blockui.Loader;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.views.View;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.request.RequestState;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import com.minecolonies.core.client.gui.modules.RequestTreeWindowModule;
import com.minecolonies.core.network.messages.server.colony.FulfillRequestMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;

import static com.minecolonies.api.util.constant.TranslationConstants.*;

/**
 * Tab of the {@link WindowColonyPanel} with the requests of the colony. Unlike the clipboard it can also fulfill them, from anywhere.
 */
class RequestsPage extends RequestTreeWindowModule
{
    /**
     * Ticks after which the server has answered.
     */
    private static final int ANSWER_TICKS = 10;

    /**
     * Whether to show only what waits for the player, or also what the colony takes care of itself.
     */
    private boolean onlyWaiting = true;

    private final Button filter;
    private final Button giveAll;

    /**
     * Ticks until the list is read again after the player did something.
     */
    private int refreshIn = 0;

    RequestsPage(final AbstractWindowSkeleton window, final IColonyView colony)
    {
        super(window, colony);

        filter = window.findPaneOfTypeByID("requestfilter", Button.class);
        giveAll = window.findPaneOfTypeByID("giveall", Button.class);
        window.registerButton("requestfilter", () -> {
            onlyWaiting = !onlyWaiting;
            refreshOpenRequests();
            updateToolbar();
        });
        window.registerButton("giveall", () -> {
            new FulfillRequestMessage(colony, null).sendToServer();
            refreshIn = ANSWER_TICKS;
        });

        final View page = window.findPaneOfTypeByID("requestpage", View.class);
        onLayoutMounted(Loader.createFromXMLFile(getLayout(), page));
        resourceList.setSize(page.getWidth(), page.getHeight());
        resourceList.setMaxHeight(page.getHeight());
        resourceList.setEmptyText(Component.translatable(PANEL_NO_REQUESTS));
        resourceList.setEmptyTextColor(WindowColonyPanel.GRAY);
        updateToolbar();
    }

    @Override
    public void onUpdate()
    {
        super.onUpdate();
        if (refreshIn > 0 && --refreshIn == 0)
        {
            refreshOpenRequests();
        }
        updateToolbar();
    }

    private void updateToolbar()
    {
        final boolean creative = Minecraft.getInstance().player.isCreative();
        filter.setText(Component.translatable(onlyWaiting ? PANEL_REQUESTS_WAITING : PANEL_REQUESTS_ALL));
        PaneBuilders.tooltipBuilder()
            .append(Component.translatable(onlyWaiting ? PANEL_REQUESTS_WAITING_TOOLTIP : PANEL_REQUESTS_ALL_TOOLTIP))
            .hoverPane(filter)
            .build();
        giveAll.setEnabled(creative);
        PaneBuilders.tooltipBuilder().append(Component.translatable(creative ? PANEL_GIVE_ALL_TOOLTIP : PANEL_CREATIVE_ONLY)).hoverPane(giveAll).build();
    }

    @Override
    protected Collection<IRequest<?>> getOpenRequests()
    {
        return onlyWaiting ? ColonyRequests.waiting(colony, true) : ColonyRequests.all(colony);
    }

    @Override
    public boolean isFulfillable(final IRequest<?> request)
    {
        if (!(request.getRequest() instanceof final IDeliverable deliverable) || request.getState().ordinal() >= RequestState.RESOLVED.ordinal())
        {
            return false;
        }

        final Player player = Minecraft.getInstance().player;
        if (player.isCreative())
        {
            return true;
        }
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++)
        {
            if (!player.getInventory().getItem(slot).isEmpty() && deliverable.matches(player.getInventory().getItem(slot)))
            {
                return true;
            }
        }
        return false;
    }

    @Override
    public void onFulfill(final @NotNull IRequest<?> request)
    {
        new FulfillRequestMessage(colony, request.getId()).sendToServer();
        refreshIn = ANSWER_TICKS;
    }

    @Override
    protected void onCancel(@NotNull final IRequest<?> request)
    {
        refreshIn = ANSWER_TICKS;
    }
}
