package com.minecolonies.core.client.gui.townhall;

import com.ldtteam.blockui.controls.Button;
import com.ldtteam.blockui.controls.ButtonHandler;
import com.ldtteam.blockui.controls.TextField;
import com.ldtteam.blockui.views.BOWindow;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.ColonyView;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

import static com.minecolonies.api.util.constant.WindowConstants.*;

/**
 * BOWindow for a town hall name entry.
 */
public class WindowTownHallNameEntry extends BOWindow implements ButtonHandler
{
    private final IColonyView colony;

    /**
     * What to do once the player is done.
     */
    private final Runnable onDone;

    /**
     * Constructor for a town hall rename entry window.
     *
     * @param c {@link ColonyView}
     */
    public WindowTownHallNameEntry(final IColonyView c)
    {
        this(c, () -> {
            if (c.getClientBuildingManager().getTownHall() != null)
            {
                c.getClientBuildingManager().getTownHall().openGui(false);
            }
        });
    }

    /**
     * Constructor for a town hall rename entry window.
     *
     * @param c      {@link ColonyView}
     * @param onDone where to go from here.
     */
    public WindowTownHallNameEntry(final IColonyView c, final Runnable onDone)
    {
        super(Identifier.fromNamespaceAndPath(Constants.MOD_ID, "gui/townhall/windowtownhallnameentry.xml"));
        this.colony = c;
        this.onDone = onDone;
    }

    @Override
    public void onOpened()
    {
        findPaneOfTypeByID(INPUT_NAME, TextField.class).setText(Component.translatable(colony.getName().toLowerCase(Locale.US)).getString());
    }

    @Override
    public void onButtonClicked(@NotNull final Button button)
    {
        if (button.getID().equals(BUTTON_DONE))
        {
            final String name = findPaneOfTypeByID(INPUT_NAME, TextField.class).getText();
            if (!name.isEmpty())
            {
                colony.setName(name);
            }
        }
        else if (!button.getID().equals(BUTTON_CANCEL))
        {
            return;
        }

        onDone.run();
    }
}
