package com.minecolonies.core.client.gui;

import com.ldtteam.blockui.Color;
import com.ldtteam.blockui.controls.Button;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.client.gui.modules.RequestTreeWindowModule;
import com.minecolonies.core.client.gui.panel.ColonyRequests;
import com.minecolonies.core.items.ItemClipboard;
import com.minecolonies.core.network.messages.server.ItemSettingMessage;
import net.minecraft.resources.Identifier;

import java.util.*;
import java.util.function.Supplier;

import static com.minecolonies.api.util.constant.WindowConstants.CLIPBOARD_TOGGLE;

/**
 * ClipBoard window.
 */
public class WindowClipBoard extends AbstractWindowSkeleton
{
    /**
     * The request tree module.
     */
    private final ClipboardRequestTreeWindowModule requestTreeWindowModule;

    /**
     * Hide or show not important requests.
     */
    private boolean showImportant;

    /**
     * Constructor of the clipboard GUI.
     *
     * @param colony the colony to check the requests for.
     */
    public WindowClipBoard(final IColonyView colony, boolean showImportant)
    {
        super(Identifier.fromNamespaceAndPath(Constants.MOD_ID, "gui/windowclipboard.xml"));
        this.showImportant = showImportant;
        this.requestTreeWindowModule = registerLayoutModule(ClipboardRequestTreeWindowModule::new, new ClipboardRequestTreeWindowModule.Options(colony, () -> this.showImportant), 16, 44);

        registerButton(CLIPBOARD_TOGGLE, this::toggleImportant);
        paintButtonState();
    }

    /**
     * Toggles the visibility of non-important requests and sends a message to
     * the server to save that setting on the clipboard item.
     *
     * @see ItemSettingMessage
     */
    private void toggleImportant()
    {
        this.showImportant = !this.showImportant;

        paintButtonState();

        new ItemSettingMessage(ItemClipboard.TAG_HIDEUNIMPORTANT, this.showImportant ? 1 : 0).sendToServer();
        requestTreeWindowModule.refreshOpenRequests();
    }

    /**
     * Paints the button state of the important toggle.
     * <p>
     * This function finds the important toggle button and sets its colors based on the state of hide.
     * If hide is true, the button is set to green. Otherwise, it is set to red.
     */
    private void paintButtonState()
    {
        final Button importantToggle = findPaneOfTypeByID("important", Button.class);

        if (this.showImportant)
        {
            importantToggle.setColors(Color.getByName("green", 0));
        }
        else
        {
            importantToggle.setColors(Color.getByName("red", 0));
        }
    }

    private static class ClipboardRequestTreeWindowModule extends RequestTreeWindowModule
    {
        private final Supplier<Boolean> showImportant;

        /**
         * Constructor to initiate the window request tree windows.
         *
         * @param parent the parenting window.
         * @param options the extra options for the module.
         */
        public ClipboardRequestTreeWindowModule(final AbstractWindowSkeleton parent, final Options options)
        {
            super(parent, options.colony);
            this.showImportant = options.showImportant;
        }

        @Override
        protected Collection<IRequest<?>> getOpenRequests()
        {
            return ColonyRequests.waiting(colony, showImportant.get());
        }

        private record Options(
            IColonyView colony,
            Supplier<Boolean> showImportant) {}
    }
}
