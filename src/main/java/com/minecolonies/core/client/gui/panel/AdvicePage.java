package com.minecolonies.core.client.gui.panel;

import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.PaneBuilders;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.Text;
import com.ldtteam.blockui.views.ScrollingList;
import com.ldtteam.shim.neoforge.items.wrapper.InvWrapper;
import com.ldtteam.structurize.client.gui.WindowExtendedBuildTool;
import com.minecolonies.api.colony.IColonyView;
import com.ldtteam.structurize.items.ModItems;
import com.minecolonies.api.util.InventoryUtils;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.core.client.gui.AbstractWindowSkeleton;
import com.minecolonies.core.client.gui.modules.IWindowModule;
import com.minecolonies.core.colony.advice.Advice;
import com.minecolonies.core.colony.advice.Advice.Goal;
import com.minecolonies.core.network.messages.server.colony.OrderBuildingMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

import static com.ldtteam.structurize.api.constants.Constants.GROUNDSTYLE_RELATIVE;
import static com.minecolonies.api.util.constant.TranslationConstants.*;
import static com.minecolonies.core.client.gui.panel.WindowColonyPanel.*;

/**
 * Tab of the {@link WindowColonyPanel} with what to build next to make the town better, the most helpful first.
 */
class AdvicePage implements IWindowModule
{
    /**
     * From which gain on the happiness is worth a number.
     */
    private static final double MIN_HAPPINESS_GAIN = 0.05;

    /**
     * How far in front of the player a new building is suggested.
     */
    private static final int PLACE_DISTANCE = 10;

    private final IColonyView   colony;
    private final ScrollingList list;

    private List<Advice> advice;

    /**
     * Counts the ticks up to the next look at the colony.
     */
    private int ticks = 0;

    AdvicePage(final AbstractWindowSkeleton window, final IColonyView colony)
    {
        this.colony = colony;
        this.advice = ColonyOutlook.advice(colony);

        window.registerButton("advised", this::follow);
        list = window.findPaneOfTypeByID("advicelist", ScrollingList.class);
        list.setDataProvider(() -> advice.size(), this::updateRow);
    }

    @Override
    public void onUpdate()
    {
        if (++ticks >= 20)
        {
            ticks = 0;
            advice = ColonyOutlook.advice(colony);
        }
    }

    /**
     * Do what a row says.
     */
    private void follow(final Button button)
    {
        final int row = list.getListElementIndexByPane(button);
        if (row < 0 || row >= advice.size())
        {
            return;
        }

        final Advice chosen = advice.get(row);
        if (chosen.pos() != null)
        {
            new OrderBuildingMessage(colony, chosen.pos(), chosen.level()).sendToServer();
            return;
        }

        final LocalPlayer player = Minecraft.getInstance().player;
        if (!player.isCreative() && !InventoryUtils.hasItemInItemHandler(new InvWrapper(player.getInventory()), stack -> stack.is(ModItems.buildTool.get())))
        {
            MessageUtils.format(WARNING_MISSING_BUILD_TOOL).sendTo(player);
            return;
        }
        final BlockPos ahead = player.blockPosition().relative(player.getDirection(), PLACE_DISTANCE);
        new WindowExtendedBuildTool(ahead, GROUNDSTYLE_RELATIVE, player.level().registryAccess()).open();
    }

    private void updateRow(final int index, final Pane row)
    {
        final Advice shown = advice.get(index);
        final Text name = row.findPaneOfTypeByID("name", Text.class);
        name.setText(ColonyOutlook.describe(shown));
        PaneBuilders.tooltipBuilder().append(ColonyOutlook.purpose(shown)).hoverPane(name).build();
        row.findPaneOfTypeByID("reason", Text.class).setText(ColonyOutlook.reason(shown));

        final Text goal = row.findPaneOfTypeByID("goal", Text.class);
        goal.setText(shown.needsResearch() ? Component.translatable(PANEL_ADVICE_RESEARCH) : helpsWith(shown));
        goal.setColors(shown.needsResearch() ? AMBER : GREEN);

        final Button button = row.findPaneOfTypeByID("advised", Button.class);
        button.setVisible(!shown.needsResearch());
        button.setText(Component.translatable(shown.pos() != null ? PANEL_ADVICE_BUILD : PANEL_ADVICE_PLACE));
        PaneBuilders.tooltipBuilder()
            .append(Component.translatable(shown.pos() != null ? PANEL_ADVICE_BUILD_TOOLTIP : PANEL_ADVICE_PLACE_TOOLTIP))
            .hoverPane(button)
            .build();
    }

    /**
     * What a project is good for, with the expected gain if there is one.
     */
    private static Component helpsWith(final Advice advice)
    {
        final Component goal = Component.translatable(PANEL_ADVICE_GOAL + advice.goal().name().toLowerCase(Locale.ROOT));
        if (advice.happinessGain() < MIN_HAPPINESS_GAIN)
        {
            return goal;
        }
        final Component gain = Component.translatable(PANEL_ADVICE_HAPPINESS_GAIN, oneDecimal(advice.happinessGain()));
        return advice.goal() == Goal.HAPPINESS ? gain : Component.translatable(PANEL_ADVICE_GOAL_AND_GAIN, goal, gain);
    }
}
