package com.minecolonies.core.client.gui.panel;

import com.ldtteam.blockui.BOScreen;
import com.ldtteam.shim.bus.api.SubscribeEvent;
import com.ldtteam.shim.neoforge.client.event.ClientPlayerNetworkEvent;
import com.ldtteam.shim.neoforge.client.event.ClientTickEvent;
import com.ldtteam.shim.neoforge.client.event.RenderGuiLayerEvent;
import com.ldtteam.shim.neoforge.client.gui.VanillaGuiLayers;
import com.minecolonies.api.client.ModKeyMappings;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.core.MineColonies;
import com.minecolonies.core.colony.advice.Advice;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.minecolonies.api.util.constant.TranslationConstants.*;

/**
 * The short summary at the top left of the screen while the player is in a colony they manage, and the key that opens {@link WindowColonyPanel}.
 */
public final class ColonyPanelHud
{
    /**
     * Ticks between two looks at the colony.
     */
    private static final int REFRESH_TICKS = 20;

    /**
     * Projects shown by name.
     */
    private static final int MAX_PROJECTS = 3;

    /**
     * Longest line, in pixels.
     */
    private static final int MAX_WIDTH = 170;

    private static final int MARGIN      = 4;
    private static final int PADDING     = 4;
    private static final int LINE_HEIGHT = 10;
    private static final int BACKGROUND  = 0x90000000;
    private static final int TEXT_COLOR  = 0xFFFFFFFF;

    /**
     * What to show right now, empty for nothing.
     */
    private static List<Component> lines = List.of();

    /**
     * Counts the ticks up to the next look at the colony.
     */
    private static int ticks = 0;

    private ColonyPanelHud()
    {
    }

    /**
     * React to the key, and look at the colony once a second.
     */
    @SubscribeEvent
    public static void onClientTick(@NotNull final ClientTickEvent.Post event)
    {
        final Minecraft mc = Minecraft.getInstance();
        while (ModKeyMappings.OPEN_COLONY_PANEL.get().consumeClick())
        {
            if (mc.player != null && mc.gui.screen() == null)
            {
                openPanel(mc.player);
            }
        }

        if (++ticks >= REFRESH_TICKS)
        {
            refresh();
        }
    }

    @SubscribeEvent
    public static void onLogout(@NotNull final ClientPlayerNetworkEvent.LoggingOut event)
    {
        lines = List.of();
        WindowColonyPanel.forgetTab();
    }

    /**
     * Draw the summary below the chat.
     */
    @SubscribeEvent
    public static void onRenderGui(@NotNull final RenderGuiLayerEvent.Pre event)
    {
        final Minecraft mc = Minecraft.getInstance();
        if (lines.isEmpty() || !event.getName().equals(VanillaGuiLayers.CHAT) || mc.gui.hud.isHidden() || mc.gui.hud.getDebugOverlay().showDebugScreen()
            || mc.gui.screen() instanceof BOScreen)
        {
            return;
        }

        final Font font = mc.font;
        final int width = Math.min(MAX_WIDTH, lines.stream().mapToInt(font::width).max().orElse(0));
        final GuiGraphicsExtractor graphics = event.getGuiGraphics();
        graphics.fill(MARGIN, MARGIN, MARGIN + width + 2 * PADDING, MARGIN + lines.size() * LINE_HEIGHT + 2 * PADDING - 1, BACKGROUND);
        int y = MARGIN + PADDING;
        for (final Component line : lines)
        {
            graphics.text(font, line, MARGIN + PADDING, y, TEXT_COLOR, true);
            y += LINE_HEIGHT;
        }
    }

    /**
     * What the summary says right now.
     *
     * @return its lines, empty if it isn't shown.
     */
    public static List<Component> getLines()
    {
        return Collections.unmodifiableList(lines);
    }

    /**
     * The colony the player is in, if they may manage it.
     *
     * @param player the player.
     * @return the colony, or null.
     */
    @Nullable
    private static IColonyView managedColony(@Nullable final Player player)
    {
        return player != null && IColonyManager.getInstance().getIColony(player.level(), player.blockPosition()) instanceof final IColonyView colony
            && colony.getPermissions().hasPermission(player, Action.MANAGE_HUTS) ? colony : null;
    }

    /**
     * Open the panel, or tell the player why not.
     */
    private static void openPanel(final Player player)
    {
        final IColonyView colony = managedColony(player);
        if (colony == null)
        {
            Minecraft.getInstance().gui.hud.setOverlayMessage(Component.translatable(PANEL_NO_COLONY), false);
            return;
        }
        new WindowColonyPanel(colony).open();
    }

    /**
     * Look at the colony again.
     */
    static void refresh()
    {
        ticks = 0;
        final IColonyView colony = MineColonies.getConfig().getClient().colonypanel.get() ? managedColony(Minecraft.getInstance().player) : null;
        lines = colony == null ? List.of() : describe(ColonySummary.of(colony), ColonyOutlook.advice(colony));
    }

    /**
     * The summary in words.
     */
    private static List<Component> describe(final ColonySummary summary, final List<Advice> advice)
    {
        final List<Component> result = new ArrayList<>();
        result.add(fit(Component.literal(summary.name()), "").copy().withStyle(ChatFormatting.GOLD));
        if (summary.raid())
        {
            result.add(Component.translatable(PANEL_HUD_RAID).withStyle(ChatFormatting.RED));
        }
        result.add(Component.translatable(PANEL_HUD_CITIZENS, summary.citizens(), summary.citizenLimit()));
        result.add(Component.translatable(PANEL_HUD_HAPPINESS, WindowColonyPanel.oneDecimal(summary.happiness()), ColonySummary.MAX_HAPPINESS));
        result.add(Component.translatable(PANEL_HUD_BUILDERS, summary.buildersAtWork(), summary.builders().size()));
        summary.projects().stream().limit(MAX_PROJECTS).forEach(project ->
            result.add(fit(WindowColonyPanel.oneLine(project.order().getDisplayName()), " " + project.progress() + "%").copy().withStyle(ChatFormatting.GRAY)));
        if (summary.projects().size() > MAX_PROJECTS)
        {
            result.add(Component.translatable(PANEL_HUD_MORE_PROJECTS, summary.projects().size() - MAX_PROJECTS).withStyle(ChatFormatting.GRAY));
        }
        result.add(highlight(Component.translatable(PANEL_HUD_REQUESTS, summary.requests()), summary.requests() > 0));
        if (!summary.attention().isEmpty())
        {
            result.add(highlight(Component.translatable(PANEL_HUD_ATTENTION, summary.attention().size()), true));
        }
        if (!advice.isEmpty())
        {
            result.add(fit(Component.translatable(PANEL_HUD_ADVICE, ColonyOutlook.describe(advice.getFirst())), "").copy().withStyle(ChatFormatting.GREEN));
        }
        result.add(Component.translatable(PANEL_HUD_HINT, ModKeyMappings.OPEN_COLONY_PANEL.get().getTranslatedKeyMessage()).withStyle(ChatFormatting.GRAY));
        return result;
    }

    private static Component highlight(final MutableComponent text, final boolean highlighted)
    {
        return highlighted ? text.withStyle(ChatFormatting.YELLOW) : text;
    }

    /**
     * Shorten a name so that it fits on a line together with what follows it.
     */
    private static Component fit(final Component name, final String end)
    {
        final Font font = Minecraft.getInstance().font;
        final String text = name.getString();
        final int room = MAX_WIDTH - font.width(end);
        return Component.literal(font.width(text) <= room ? text + end : font.plainSubstrByWidth(text, room - font.width("...")) + "..." + end);
    }
}
