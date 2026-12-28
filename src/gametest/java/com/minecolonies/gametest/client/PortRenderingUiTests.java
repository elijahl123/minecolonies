package com.minecolonies.gametest.client;

import com.ldtteam.domumornamentum.block.ModBlocks;
import com.ldtteam.domumornamentum.client.model.data.MaterialTextureData;
import com.ldtteam.domumornamentum.client.screens.ArchitectsCutterScreen;
import com.ldtteam.domumornamentum.block.decorative.PanelBlock;
import com.ldtteam.domumornamentum.container.ArchitectsCutterContainer;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.storage.rendering.RenderingCache;
import com.ldtteam.structurize.storage.rendering.types.BlueprintPreviewData;
import com.ldtteam.structurize.storage.rendering.types.BoxPreviewData;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.inventory.container.ContainerCrafting;
import com.minecolonies.core.client.gui.WindowBannerPicker;
import com.minecolonies.core.client.gui.containers.WindowCrafting;
import com.minecolonies.core.client.gui.containers.WindowRack;
import com.minecolonies.core.client.gui.townhall.WindowMainPage;
import com.minecolonies.core.colony.buildings.views.AbstractBuildingView;
import com.minecolonies.core.colony.buildings.moduleviews.CraftingModuleView;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import com.minecolonies.core.network.messages.server.colony.building.OpenCraftingGUIMessage;
import com.minecolonies.core.tileentities.TileEntityRack;
import com.minecolonies.gametest.framework.ColonyFixture;
import com.minecolonies.gametest.ui.UiBridge;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.minecolonies.gametest.client.UiTestSupport.assertThat;
import static com.minecolonies.gametest.client.UiTestSupport.closeScreen;
import static com.minecolonies.gametest.client.UiTestSupport.screenshot;

/**
 * UI-17 .. UI-20 (docs/e2e-tests/ui.md): previews drawn in the world and the container windows, which don't go through BlockUI.
 */
final class PortRenderingUiTests
{
    /**
     * Blueprint shown by UI-17: a small house with windows, doors and chests.
     */
    private static final String BLUEPRINT = "fundamentals/builder1.blueprint";

    private static final String PREVIEW_KEY = "minecolonies-gametest-ui17";

    /**
     * Free spot in the air, west of the colony arena.
     */
    private static final BlockPos PREVIEW_POS = new BlockPos(20, 40, 20);

    /**
     * Floor of the scenes with blocks to click on.
     */
    private static final BlockPos WORKBENCH = new BlockPos(26, 60, 26);

    private PortRenderingUiTests()
    {
    }

    /**
     * UI-17: a blueprint preview and a selection box are drawn in the world: opaque, see-through, and see-through with "improved transparency".
     */
    static void blueprintPreview(final ClientGameTestContext context, final TestServerContext server, final List<Path> shots) throws IOException
    {
        closeScreen(context);
        server.runCommand("clear @a");
        server.runCommand("fill 20 44 0 20 44 0 minecraft:barrier");
        server.runCommand("tp @a 20.5 50 0.5 0 25");
        context.waitTicks(40);
        final Path empty = screenshot(context, "ui17-no-preview");
        shots.add(empty);

        try
        {
            context.runOnClient(mc -> {
                final Blueprint blueprint = StructurePacks.getBlueprint(ColonyFixture.DEFAULT_PACK, BLUEPRINT, mc.level.registryAccess());
                assertThat(blueprint != null, "Blueprint " + BLUEPRINT + " not found on the client");
                final BlueprintPreviewData data = new BlueprintPreviewData(false);
                data.setPos(PREVIEW_POS);
                data.setBlueprint(blueprint);
                RenderingCache.queue(PREVIEW_KEY, data);
                RenderingCache.queue(PREVIEW_KEY,
                  new BoxPreviewData(PREVIEW_POS.offset(-9, -2, -9), PREVIEW_POS.offset(9, 12, 9), Optional.of(PREVIEW_POS)));
            });
            context.waitTicks(20);
            final Path opaque = screenshot(context, "ui17-preview-opaque");
            shots.add(opaque);

            context.runOnClient(mc -> RenderingCache.getBlueprintPreviewData(PREVIEW_KEY).setOverridePreviewTransparency(0.5f));
            context.waitTicks(10);
            final Path transparent = screenshot(context, "ui17-preview-transparent");
            shots.add(transparent);

            context.runOnClient(mc -> mc.options.improvedTransparency().set(true));
            context.waitTicks(20);
            final Path improved = screenshot(context, "ui17-preview-improved-transparency");
            shots.add(improved);

            final double opaqueShare = changedShare(empty, opaque);
            final double transparentShare = changedShare(empty, transparent);
            final double improvedShare = changedShare(empty, improved);
            assertThat(opaqueShare > 0.05, "The opaque preview changed only " + opaqueShare + " of the picture");
            assertThat(transparentShare > 0.05, "The see-through preview changed only " + transparentShare + " of the picture");
            assertThat(improvedShare > 0.05, "The see-through preview with improved transparency changed only " + improvedShare + " of the picture");
            assertThat(changedShare(opaque, transparent) > 0.03, "The see-through preview looks like the opaque one");
        }
        finally
        {
            context.runOnClient(mc -> {
                RenderingCache.removeBlueprint(PREVIEW_KEY);
                RenderingCache.removeBox(PREVIEW_KEY);
                mc.options.improvedTransparency().set(false);
            });
        }
        context.waitTicks(5);
    }

    /**
     * UI-18: the architect's cutter window: puts the materials in with the mouse, gets the cut block, and shows its placement preview.
     */
    static void architectsCutter(final ClientGameTestContext context, final TestServerContext server, final List<Path> shots) throws IOException
    {
        prepareWorkbench(context, server, ModBlocks.getInstance().getArchitectsCutter());
        server.runOnServer(s -> {
            final ServerPlayer player = player(s);
            player.getInventory().setItem(0, new ItemStack(Items.OAK_PLANKS, 16));
            player.getInventory().setItem(1, new ItemStack(Items.DEEPSLATE, 16));
            use(player);
        });
        context.waitFor(mc -> mc.gui.screen() instanceof ArchitectsCutterScreen, 200);
        context.waitTicks(10);
        shots.add(screenshot(context, "ui18-cutter-empty"));

        // Select the timber frames, which are made of two materials.
        final int group = context.computeOnClient(mc -> {
            final List<Map.Entry<Identifier, List<ItemStack>>> groups = new ArrayList<>(ModBlocks.getInstance().getOrComputeItemGroups().entrySet());
            for (int i = 0; i < groups.size(); i++)
            {
                if (groups.get(i).getValue().getFirst().is(ModBlocks.getInstance().getTimberFrames().getFirst().asItem()))
                {
                    return i;
                }
            }
            throw new AssertionError("The cutter has no group of timber frames: " + groups);
        });
        final int groups = context.computeOnClient(mc -> ModBlocks.getInstance().getOrComputeItemGroups().size());
        for (final int button : new int[] {group, groups})
        {
            context.runOnClient(mc -> {
                ((ArchitectsCutterContainer) mc.player.containerMenu).clickMenuButton(mc.player, button);
                mc.gameMode.handleInventoryButtonClick(mc.player.containerMenu.containerId, button);
            });
            context.waitTicks(3);
        }

        final int firstPlayerSlot = context.computeOnClient(mc -> playerSlot(mc.player.containerMenu, 0));
        clickSlot(context, firstPlayerSlot);
        clickSlot(context, 0);
        clickSlot(context, firstPlayerSlot + 1);
        clickSlot(context, 1);
        context.waitTicks(10);
        shots.add(screenshot(context, "ui18-cutter-materials"));
        final ItemStack output = server.computeOnServer(s -> ((ArchitectsCutterContainer) player(s).containerMenu).outputInventorySlot.getItem().copy());
        assertThat(!output.isEmpty(), "The architect's cutter has no output for oak planks and deepslate");
        final boolean shown = context.computeOnClient(mc -> ItemStack.isSameItemSameComponents(((ArchitectsCutterContainer) mc.player.containerMenu).outputInventorySlot.getItem(), output));
        assertThat(shown, "The client doesn't show the cutter's output " + output);
        closeScreen(context);
        context.runOnClient(mc -> mc.player.closeContainer());

        // Placement preview: only panels and posts have one.
        server.runCommand("clear @a");
        context.waitTicks(20);
        final Path without = screenshot(context, "ui18-no-placement-preview");
        shots.add(without);
        server.runOnServer(s -> {
            final ItemStack panel = new ItemStack(ModBlocks.getInstance().getPanel());
            new MaterialTextureData(Map.of(PanelBlock.COMPONENTS.getFirst().getId(), Blocks.OAK_PLANKS)).writeToItemStack(panel);
            player(s).setItemInHand(InteractionHand.MAIN_HAND, panel);
        });
        context.waitTicks(20);
        final Path with = screenshot(context, "ui18-placement-preview");
        shots.add(with);
        // Only the middle of the picture: the held item, the hotbar and recipe toasts are outside of it.
        final double share = changedShare(without, with, 0.35, 0.3, 0.65, 0.7);
        assertThat(share > 0.05, "The placement preview of a panel changed only " + share + " of the middle of the picture");
    }

    /**
     * UI-19: rack window (a slot is emptied with the mouse) and crafting teaching window (a recipe is laid out with the mouse).
     */
    static void containers(final ClientGameTestContext context, final TestServerContext server, final UiBridge.Colony colony, final List<Path> shots)
    {
        prepareWorkbench(context, server, com.minecolonies.api.blocks.ModBlocks.blockRack);
        server.runOnServer(s -> {
            final ServerPlayer player = player(s);
            ((TileEntityRack) player.level().getBlockEntity(WORKBENCH)).getInventory().setStackInSlot(0, new ItemStack(Items.DIAMOND, 5));
            use(player);
        });
        context.waitFor(mc -> mc.gui.screen() instanceof WindowRack, 200);
        context.waitTicks(10);
        shots.add(screenshot(context, "ui19-rack"));
        final int hotbar = context.computeOnClient(mc -> playerSlot(mc.player.containerMenu, 0));
        clickSlot(context, 0);
        clickSlot(context, hotbar);
        context.waitTicks(5);
        shots.add(screenshot(context, "ui19-rack-item-moved"));
        final ItemStack moved = server.computeOnServer(s -> player(s).getInventory().getItem(0).copy());
        assertThat(moved.is(Items.DIAMOND) && moved.getCount() == 5, "The rack's diamonds should be in the hotbar, found " + moved);
        context.runOnClient(mc -> mc.player.closeContainer());
        context.waitTicks(5);

        server.runOnServer(s -> {
            player(s).getInventory().clearContent();
            player(s).getInventory().setItem(0, new ItemStack(Items.OAK_LOG, 1));
        });
        // The server only opens the window for a player next to the hut.
        final BlockPos hut = colony.builder();
        server.runCommand("tp @a " + (hut.getX() + 1.5) + " " + (hut.getY() + 1) + " " + (hut.getZ() + 0.5));
        context.waitTicks(20);
        context.runOnClient(mc -> {
            final IBuildingView view = IColonyManager.getInstance().getBuildingView(mc.level.dimension(), colony.builder());
            final CraftingModuleView module = view.getModuleViewByType(CraftingModuleView.class);
            new OpenCraftingGUIMessage((AbstractBuildingView) view, module.getProducer().getRuntimeID()).sendToServer();
        });
        context.waitFor(mc -> mc.gui.screen() instanceof WindowCrafting, 200);
        context.waitTicks(10);
        final int log = context.computeOnClient(mc -> playerSlot(mc.player.containerMenu, 0));
        clickSlot(context, log);
        clickSlot(context, 1);
        context.waitTicks(10);
        shots.add(screenshot(context, "ui19-crafting-teaching"));
        final ItemStack result = server.computeOnServer(s -> ((ContainerCrafting) player(s).containerMenu).getSlot(0).getItem().copy());
        assertThat(result.is(Items.OAK_PLANKS), "Teaching an oak log should give oak planks, gives " + result);
        context.runOnClient(mc -> mc.player.closeContainer());
        context.waitTicks(5);
    }

    /**
     * UI-20: the banner picker of the town hall (a plain Minecraft screen): draws the flag and the pattern buttons.
     */
    static void bannerPicker(final ClientGameTestContext context, final UiBridge.Colony colony, final List<Path> shots)
    {
        context.runOnClient(mc -> {
            final BuildingTownHall.View view = (BuildingTownHall.View) IColonyManager.getInstance().getBuildingView(mc.level.dimension(), colony.townHall());
            mc.gui.setScreen(new WindowBannerPicker(view.getColony(), new WindowMainPage(view), new AtomicBoolean(true)));
        });
        context.waitFor(mc -> mc.gui.screen() instanceof WindowBannerPicker, 200);
        context.waitTicks(10);
        shots.add(screenshot(context, "ui20-banner-picker"));

        // The patterns show once a layer above the base is selected.
        click(context, screen -> screen instanceof final WindowBannerPicker.LayerButton button && button.getMessage().getString().equals("1"));
        shots.add(screenshot(context, "ui20-banner-picker-patterns"));
        click(context, screen -> screen instanceof WindowBannerPicker.PatternButton);
        shots.add(screenshot(context, "ui20-banner-picker-pattern-chosen"));
        closeScreen(context);
    }

    /**
     * Places the block on a floor in the air, clears the player's inventory and puts the player in front of it, looking at it.
     */
    private static void prepareWorkbench(final ClientGameTestContext context, final TestServerContext server, final Block block)
    {
        closeScreen(context);
        server.runCommand("fill 20 59 20 32 59 32 minecraft:smooth_stone");
        server.runCommand("clear @a");
        server.runOnServer(s -> player(s).level().setBlockAndUpdate(WORKBENCH, block.defaultBlockState()));
        server.runCommand("tp @a 26.5 60 23.5 0 35");
        context.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        context.waitTicks(30);
    }

    private static ServerPlayer player(final net.minecraft.server.MinecraftServer server)
    {
        return server.getPlayerList().getPlayers().getFirst();
    }

    /**
     * Right-clicks the block at {@link #WORKBENCH} with an empty hand.
     */
    private static void use(final ServerPlayer player)
    {
        player.gameMode.useItemOn(player, player.level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
          new BlockHitResult(Vec3.atCenterOf(WORKBENCH), Direction.NORTH, WORKBENCH, false));
    }

    /**
     * @return the menu's slot number of a slot of the player's inventory.
     */
    private static int playerSlot(final net.minecraft.world.inventory.AbstractContainerMenu menu, final int inventorySlot)
    {
        for (final Slot slot : menu.slots)
        {
            if (slot.container instanceof net.minecraft.world.entity.player.Inventory && slot.getContainerSlot() == inventorySlot)
            {
                return slot.index;
            }
        }
        throw new AssertionError("The menu has no slot for inventory slot " + inventorySlot);
    }

    /**
     * Clicks the first widget of the screen that matches.
     */
    private static void click(final ClientGameTestContext context, final Predicate<GuiEventListener> filter)
    {
        clickAt(context, mc -> (AbstractWidget) mc.gui.screen().children().stream().filter(filter).findFirst()
          .orElseThrow(() -> new AssertionError("The screen doesn't have the widget to click")));
    }

    /**
     * Moves the simulated mouse over the slot's widget and clicks it.
     */
    private static void clickSlot(final ClientGameTestContext context, final int index)
    {
        clickAt(context, mc -> findSlot((AbstractContainerScreen<?>) mc.gui.screen(), index));
    }

    private static void clickAt(final ClientGameTestContext context, final Function<Minecraft, AbstractWidget> target)
    {
        final double[] pos = context.computeOnClient(mc -> {
            final AbstractWidget widget = target.apply(mc);
            final int scale = mc.getWindow().getGuiScale();
            return new double[] {(widget.getX() + widget.getWidth() / 2.0) * scale, (widget.getY() + widget.getHeight() / 2.0) * scale};
        });
        context.getInput().setCursorPos(pos[0], pos[1]);
        context.waitTicks(2);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        // Long enough that two clicks on neighbouring slots never count as a double click.
        context.waitTicks(8);
    }


    private static SlotWidget findSlot(final AbstractContainerScreen<?> screen, final int index)
    {
        for (final var child : screen.children())
        {
            if (child instanceof final net.minecraft.client.gui.components.inventory.SlotGroup group)
            {
                for (final SlotWidget widget : group.children())
                {
                    if (widget.slot().index == index)
                    {
                        return widget;
                    }
                }
            }
        }
        throw new AssertionError("The screen has no widget for slot " + index);
    }

    /**
     * @return the share of pixels that clearly differ between two screenshots.
     */
    private static double changedShare(final Path first, final Path second) throws IOException
    {
        return changedShare(first, second, 0, 0, 1, 1);
    }

    /**
     * @return the share of pixels that clearly differ in a part of two screenshots, given as fractions of the picture.
     */
    private static double changedShare(final Path first, final Path second, final double left, final double top, final double right, final double bottom)
      throws IOException
    {
        final BufferedImage a = ImageIO.read(first.toFile());
        final BufferedImage b = ImageIO.read(second.toFile());
        int changed = 0;
        int all = 0;
        for (int x = (int) (left * a.getWidth()); x < (int) (right * a.getWidth()); x++)
        {
            for (int y = (int) (top * a.getHeight()); y < (int) (bottom * a.getHeight()); y++)
            {
                all++;
                final int p = a.getRGB(x, y);
                final int q = b.getRGB(x, y);
                final int difference = Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255));
                if (difference > 24)
                {
                    changed++;
                }
            }
        }
        return (double) changed / all;
    }
}
