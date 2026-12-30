package com.minecolonies.gametest.client;

import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.views.BOWindow;
import com.ldtteam.blockui.views.ScrollingContainer;
import com.ldtteam.blockui.views.ScrollingList;
import com.ldtteam.blockui.views.View;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.workorders.IServerWorkOrder;
import com.minecolonies.core.client.gui.citizen.MainWindowCitizen;
import com.minecolonies.core.client.gui.panel.ColonyOutlook;
import com.minecolonies.core.client.gui.panel.ColonyPanelHud;
import com.minecolonies.core.client.gui.panel.WindowColonyPanel;
import com.minecolonies.core.colony.advice.Advice;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import com.minecolonies.gametest.ui.UiBridge;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static com.minecolonies.gametest.client.UiTestSupport.*;

/**
 * UI-23: the summary at the top left of the screen and the colony panel behind it.
 */
final class ColonyPanelUiTests
{
    private ColonyPanelUiTests()
    {
    }

    static void panel(final ClientGameTestContext context, final TestServerContext server, final UiBridge.Colony colony, final List<Path> shots)
    {
        // Far from both huts: the panel has to work from anywhere in the colony.
        final BlockPos stand = colony.townHall().offset(0, 0, -6);
        server.runOnServer(s -> player(s).teleportTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5));
        closeScreen(context);

        // Two projects, no materials.
        server.runOnServer(s -> {
            final IColony serverColony = colonyOf(s, colony);
            serverColony.getServerBuildingManager().getBuilding(colony.builder()).requestUpgrade(player(s), colony.builder());
            serverColony.getServerBuildingManager().getBuilding(colony.secondBuilder()).requestUpgrade(player(s), colony.secondBuilder());
        });
        server.waitFor(s -> hut(s, colony, colony.builder()).hasWorkOrder() && hut(s, colony, colony.secondBuilder()).hasWorkOrder(), 2000);
        server.waitFor(s -> !requests(s, colony, colony.builder()).isEmpty() && !requests(s, colony, colony.secondBuilder()).isEmpty()
            && !hut(s, colony, colony.builder()).getNeededResources().isEmpty(), 6000);
        context.waitTicks(60);

        final String name = server.computeOnServer(s -> colonyOf(s, colony).getName());
        final List<String> summary = context.computeOnClient(mc -> ColonyPanelHud.getLines().stream().map(Component::getString).toList());
        assertThat(!summary.isEmpty() && summary.getFirst().startsWith(name.substring(0, 10)), "The summary should name the colony '" + name + "'. Lines: " + summary);
        assertTranslated("Summary", summary);
        shots.add(screenshot(context, "ui23-summary"));

        // Overview
        context.getInput().pressKey(InputConstants.KEY_K);
        final WindowColonyPanel panel = panelOnScreen(context);
        context.waitTicks(10);
        shots.add(screenshot(context, "ui23-overview"));
        assertThat(name.equals(textOf(context, panel, "colonyname")), "Colony name should be '" + name + "', panel shows '" + textOf(context, panel, "colonyname") + "'");
        final int citizens = server.computeOnServer(s -> colonyOf(s, colony).getCitizenManager().getCurrentCitizenCount());
        assertThat(texts(context, panel).stream().anyMatch(text -> text.startsWith(citizens + " / ")), citizens + " citizens expected. Texts: " + texts(context, panel));
        assertTranslated("Overview", texts(context, panel));
        final double[] corner = context.computeOnClient(mc -> screenPosition(panel, panel));
        assertThat(corner[0] <= 10 && corner[1] <= 10, "The panel should be at the top left, it is at " + corner[0] + ", " + corner[1]);

        // Build next: the list says the same as the advisor, and a new building opens the build tool
        clickTab(context, panel, WindowColonyPanel.Tab.ADVICE);
        final List<Advice> advice = adviceNow(context, colony);
        assertThat(!advice.isEmpty(), "There should be something to recommend");
        final String best = context.computeOnClient(mc -> ColonyOutlook.describe(advice.getFirst()).getString());
        assertThat(texts(context, panel).contains(best), "The best advice '" + best + "' should be on the page. Texts: " + texts(context, panel));
        assertTranslated("Advice", texts(context, panel));
        for (final Advice each : advice)
        {
            assertTranslated("Advice", context.computeOnClient(mc -> List.of(ColonyOutlook.describe(each).getString(), ColonyOutlook.reason(each).getString(), ColonyOutlook.purpose(each).getString())));
        }
        assertThat(context.computeOnClient(mc -> ColonyPanelHud.getLines().stream().anyMatch(line -> line.getString().startsWith("Build next"))), "The summary should name the best advice");
        shots.add(screenshot(context, "ui23-advice"));
        final Advice place = advice.stream().filter(each -> each.pos() == null && !each.needsResearch()).findFirst().orElseThrow();
        final int placeRow = adviceNow(context, colony).indexOf(place);
        pressRow(context, panel, "advicelist", advice.size(), placeRow, "advised");
        context.waitFor(mc -> mc.gui.screen() instanceof final BOScreen screen && !(screen.getWindow() instanceof WindowColonyPanel), 200);
        context.waitTicks(20);
        shots.add(screenshot(context, "ui23-advice-place"));
        closeScreen(context);
        context.getInput().pressKey(InputConstants.KEY_K);
        final WindowColonyPanel reopened = panelOnScreen(context);
        context.waitTicks(10);
        actions(context, server, colony, reopened, shots);
    }

    /**
     * The tabs behind the first two.
     */
    private static void actions(
        final ClientGameTestContext context, final TestServerContext server, final UiBridge.Colony colony, final WindowColonyPanel panel, final List<Path> shots)
    {
        // Builders
        clickTab(context, panel, WindowColonyPanel.Tab.BUILDERS);
        shots.add(screenshot(context, "ui23-builders"));
        assertTranslated("Builders", texts(context, panel));
        final int before = server.computeOnServer(s -> items(hut(s, colony, colony.builder())) + items(hut(s, colony, colony.secondBuilder())));
        press(context, panel, "supply");
        server.waitFor(s -> items(hut(s, colony, colony.builder())) + items(hut(s, colony, colony.secondBuilder())) > before, 200);
        press(context, panel, "autosupply");
        server.waitFor(s -> colonyOf(s, colony).getSettings().getSetting(BuildingTownHall.CREATIVE_SUPPLY).getValue(), 200);
        server.waitFor(s -> requests(s, colony, colony.builder()).isEmpty() && requests(s, colony, colony.secondBuilder()).isEmpty(), 400);
        context.waitTicks(60);
        shots.add(screenshot(context, "ui23-builders-supplied"));
        server.runCommand("gamemode survival @a");
        context.waitFor(mc -> !panel.findPaneOfTypeByID("supplyall", Button.class).isEnabled(), 200);
        context.waitTicks(5);
        shots.add(screenshot(context, "ui23-builders-survival"));
        server.runCommand("gamemode creative @a");
        context.waitFor(mc -> panel.findPaneOfTypeByID("supplyall", Button.class).isEnabled(), 200);
        press(context, panel, "autosupply");
        server.waitFor(s -> !colonyOf(s, colony).getSettings().getSetting(BuildingTownHall.CREATIVE_SUPPLY).getValue(), 200);

        final double[] help = context.computeOnClient(mc -> screenPosition(panel, panel.findPaneByID("supplyall")));
        context.getInput().setCursorPos(help[0] + 20, help[1] + 10);
        context.waitTicks(10);
        shots.add(screenshot(context, "ui23-builders-tooltip"));

        // Projects
        final int first = server.computeOnServer(s -> hut(s, colony, colony.builder()).getWorkOrder().getID());
        final int second = server.computeOnServer(s -> hut(s, colony, colony.secondBuilder()).getWorkOrder().getID());
        clickTab(context, panel, WindowColonyPanel.Tab.PROJECTS);
        shots.add(screenshot(context, "ui23-projects"));
        assertTranslated("Projects", texts(context, panel));
        final boolean firstLeads = server.computeOnServer(s -> priority(s, colony, first) >= priority(s, colony, second));
        press(context, panel, "later");
        server.waitFor(s -> firstLeads ? priority(s, colony, first) < priority(s, colony, second) : priority(s, colony, first) > priority(s, colony, second), 200);

        // Requests: a stock of something nobody has, so that there is one for sure
        server.runOnServer(s -> hut(s, colony, colony.builder())
            .createRequest(new com.minecolonies.api.colony.requestsystem.requestable.Stack(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SPONGE), 5, 5), true));
        clickTab(context, panel, WindowColonyPanel.Tab.REQUESTS);
        context.waitFor(mc -> {
            final Button fulfill = panel.findPaneByID("requestpage") instanceof final com.ldtteam.blockui.views.View page ? page.findPaneOfTypeByID("fulfill", Button.class) : null;
            return fulfill != null && fulfill.isVisible();
        }, 400);
        context.waitTicks(5);
        shots.add(screenshot(context, "ui23-requests"));
        assertTranslated("Requests", texts(context, panel));
        press(context, panel, "giveall");
        server.waitFor(s -> requests(s, colony, colony.builder()).stream().noneMatch(request -> request.getShortDisplayString().getString().contains("Sponge"))
            && hasSponge(hut(s, colony, colony.builder())), 400);
        press(context, panel, "requestfilter");
        context.waitTicks(10);
        shots.add(screenshot(context, "ui23-requests-all"));

        // Citizens
        clickTab(context, panel, WindowColonyPanel.Tab.CITIZENS);
        shots.add(screenshot(context, "ui23-citizens"));
        assertTranslated("Citizens", texts(context, panel));
        press(context, panel, "citizen");
        context.waitFor(mc -> mc.gui.screen() instanceof final BOScreen screen && screen.getWindow() instanceof MainWindowCitizen, 200);
        context.waitTicks(5);
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        panelOnScreen(context);

        // Settings
        clickTab(context, panel, WindowColonyPanel.Tab.SETTINGS);
        shots.add(screenshot(context, "ui23-settings"));
        assertTranslated("Settings", texts(context, panel));
        final boolean tape = server.computeOnServer(s -> colonyOf(s, colony).getSettings().getSetting(BuildingTownHall.CONSTRUCTION_TAPE).getValue());
        context.runOnClient(mc -> ((com.ldtteam.blockui.views.View) panel.findPaneByID("settape")).findPaneOfTypeByID("trigger", Button.class).handleClick(1, 1));
        server.waitFor(s -> colonyOf(s, colony).getSettings().getSetting(BuildingTownHall.CONSTRUCTION_TAPE).getValue() != tape, 200);
        press(context, panel, "summary");
        assertThat(context.computeOnClient(mc -> ColonyPanelHud.getLines().isEmpty()), "The summary should be off");
        press(context, panel, "summary");
        assertThat(context.computeOnClient(mc -> !ColonyPanelHud.getLines().isEmpty()), "The summary should be on again");

        // The key also closes the panel, and the next time it starts where it was left.
        context.getInput().pressKey(InputConstants.KEY_K);
        context.waitFor(mc -> mc.gui.screen() == null, 200);
        context.getInput().pressKey(InputConstants.KEY_K);
        final WindowColonyPanel again = panelOnScreen(context);
        assertThat(context.computeOnClient(mc -> again.findPaneByID("settings").isVisible()), "The panel should open with the last tab");
        closeScreen(context);

        server.runOnServer(s -> {
            colonyOf(s, colony).getWorkManager().removeWorkOrder(first);
            colonyOf(s, colony).getWorkManager().removeWorkOrder(second);
        });
        server.waitFor(s -> !hut(s, colony, colony.builder()).hasWorkOrder() && !hut(s, colony, colony.secondBuilder()).hasWorkOrder(), 400);
        orderAdvised(context, server, colony, shots);
    }

    /**
     * With the builders' huts free again, one of them is worth an upgrade: order it from the list, and it leaves the list.
     */
    private static void orderAdvised(final ClientGameTestContext context, final TestServerContext server, final UiBridge.Colony colony, final List<Path> shots)
    {
        context.waitTicks(60);
        context.getInput().pressKey(InputConstants.KEY_K);
        final WindowColonyPanel panel = panelOnScreen(context);
        context.waitTicks(10);
        clickTab(context, panel, WindowColonyPanel.Tab.ADVICE);
        final List<Advice> advice = adviceNow(context, colony);
        final Advice upgrade = advice.stream().filter(each -> each.pos() != null).findFirst().orElseThrow(() -> new AssertionError("No upgrade in " + advice));
        pressRow(context, panel, "advicelist", advice.size(), advice.indexOf(upgrade), "advised");
        shots.add(screenshot(context, "ui23-advice-upgrade"));
        server.waitFor(s -> orderAt(s, colony, upgrade.pos()) != null, 200);
        context.waitFor(mc -> ColonyOutlook.advice(viewOf(colony)).stream().noneMatch(each -> upgrade.pos().equals(each.pos())), 400);
        closeScreen(context);
        server.runOnServer(s -> colonyOf(s, colony).getWorkManager().removeWorkOrder(orderAt(s, colony, upgrade.pos()).getID()));
        server.waitFor(s -> orderAt(s, colony, upgrade.pos()) == null, 200);
    }

    private static List<Advice> adviceNow(final ClientGameTestContext context, final UiBridge.Colony colony)
    {
        return context.computeOnClient(mc -> ColonyOutlook.advice(viewOf(colony)));
    }

    private static IColonyView viewOf(final UiBridge.Colony colony)
    {
        return IColonyManager.getInstance().getColonyView(colony.colonyId(), Level.OVERWORLD);
    }

    private static IServerWorkOrder orderAt(final MinecraftServer server, final UiBridge.Colony colony, final BlockPos pos)
    {
        return colonyOf(server, colony).getWorkManager().getWorkOrders().values().stream().filter(order -> order.getLocation().equals(pos)).findFirst().orElse(null);
    }

    private static WindowColonyPanel panelOnScreen(final ClientGameTestContext context)
    {
        context.waitFor(mc -> mc.gui.screen() instanceof final BOScreen screen && screen.getWindow() instanceof WindowColonyPanel, 200);
        return context.computeOnClient(mc -> (WindowColonyPanel) ((BOScreen) mc.gui.screen()).getWindow());
    }

    /**
     * Clicks a tab with the simulated mouse, where it is on the screen.
     */
    private static void clickTab(final ClientGameTestContext context, final BOWindow window, final WindowColonyPanel.Tab tab)
    {
        final String id = tab.name().toLowerCase(java.util.Locale.ROOT);
        final double[] pos = context.computeOnClient(mc -> screenPosition(window, window.findPaneByID("icon" + id)));
        context.getInput().setCursorPos(pos[0] + 10, pos[1] + 10);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(5);
        assertThat(context.computeOnClient(mc -> window.findPaneByID(id).isVisible()), "Tab " + id + " didn't open");
        context.getInput().setCursorPos(800, 400);
        context.waitTicks(5);
    }

    /**
     * Top left corner of a pane, in pixels of the screen.
     */
    private static double[] screenPosition(final BOWindow window, final Pane pane)
    {
        final double scale = window.getScreen().getRenderScale();
        double x = 0;
        double y = 0;
        for (Pane current = pane; current != null && current != window; current = current.getParent())
        {
            x += current.getX();
            y += current.getY();
        }
        final double freeX = window.getScreen().getFramebufferWidth() - window.getWidth() * scale;
        final double freeY = window.getScreen().getFramebufferHeight() - window.getHeight() * scale;
        return new double[] {window.getScreenX(freeX, scale) + x * scale, window.getScreenY(freeY, scale) + y * scale};
    }

    /**
     * Presses the first button with this id.
     */
    private static void press(final ClientGameTestContext context, final BOWindow window, final String id)
    {
        context.runOnClient(mc -> {
            final Button button = window.findPaneOfTypeByID(id, Button.class);
            assertThat(button != null && button.isVisible() && button.isEnabled(), "Button '" + id + "' is missing or disabled");
            button.handleClick(1, 1);
        });
    }

    /**
     * Presses a button in a row of a list, also if the row is further down.
     */
    private static void pressRow(final ClientGameTestContext context, final BOWindow window, final String list, final int count, final int row, final String id)
    {
        // Rows only exist once they were in sight, so go there step by step.
        for (int seen = 0; seen <= row; seen++)
        {
            final int next = seen;
            context.runOnClient(mc -> rowsOf(window, list).setScrollY((double) next * rowsOf(window, list).getContentHeight() / Math.max(1, count)));
            context.waitTicks(2);
        }
        context.runOnClient(mc -> {
            final View rows = rowsOf(window, list);
            final Button button = ((View) rows.getChildren().get(row)).findPaneOfTypeByID(id, Button.class);
            assertThat(button.isVisible() && button.isEnabled(), "Button '" + id + "' in row " + row + " is hidden or disabled");
            button.handleClick(1, 1);
        });
    }

    private static ScrollingContainer rowsOf(final BOWindow window, final String list)
    {
        return (ScrollingContainer) window.findPaneOfTypeByID(list, ScrollingList.class).getChildren().stream().filter(ScrollingContainer.class::isInstance).findFirst().orElseThrow();
    }

    private static ServerPlayer player(final MinecraftServer server)
    {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static IColony colonyOf(final MinecraftServer server, final UiBridge.Colony colony)
    {
        return IColonyManager.getInstance().getColonyByDimension(colony.colonyId(), Level.OVERWORLD);
    }

    private static BuildingBuilder hut(final MinecraftServer server, final UiBridge.Colony colony, final BlockPos pos)
    {
        return (BuildingBuilder) colonyOf(server, colony).getServerBuildingManager().getBuilding(pos);
    }

    private static int priority(final MinecraftServer server, final UiBridge.Colony colony, final int order)
    {
        return colonyOf(server, colony).getWorkManager().getWorkOrder(order).getPriority();
    }

    private static Collection<IRequest<?>> requests(final MinecraftServer server, final UiBridge.Colony colony, final BlockPos pos)
    {
        final BuildingBuilder hut = hut(server, colony, pos);
        final List<IRequest<?>> requests = new ArrayList<>(hut.getOpenRequests(-1));
        hut.getAllAssignedCitizen().forEach(citizen -> requests.addAll(hut.getOpenRequests(citizen.getId())));
        return requests;
    }

    private static int items(final IBuilding building)
    {
        return com.minecolonies.api.util.InventoryUtils.getCountFromBuilding(building, stack -> !stack.isEmpty());
    }

    private static boolean hasSponge(final IBuilding building)
    {
        return com.minecolonies.api.util.InventoryUtils.getCountFromBuilding(building, stack -> stack.is(net.minecraft.world.item.Items.SPONGE)) >= 5;
    }
}
