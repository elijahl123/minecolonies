package com.minecolonies.core.network.messages.server.colony.building.builder;

import com.ldtteam.common.network.PlayMessageType;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.network.messages.server.AbstractBuildingServerMessage;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import com.ldtteam.shim.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * Makes a builder's hut join another hut's current project, or leave it again.
 */
public class BuilderHelpWorkOrderMessage extends AbstractBuildingServerMessage<BuildingBuilder>
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forServer(Constants.MOD_ID, "builder_help_work_order", BuilderHelpWorkOrderMessage::new);

    private final int workOrder;

    /**
     * If the hut joins the project, else it leaves.
     */
    private final boolean join;

    /**
     * Creates a new message.
     *
     * @param building View of the building to read data from.
     * @param workOrder workorder id.
     * @param join      true to join the project, false to leave it.
     */
    public BuilderHelpWorkOrderMessage(@NotNull final IBuildingView building, final int workOrder, final boolean join)
    {
        super(TYPE, building);
        this.workOrder = workOrder;
        this.join = join;
    }

    protected BuilderHelpWorkOrderMessage(final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        workOrder = buf.readInt();
        join = buf.readBoolean();
    }

    @Override
    protected void toBytes(final RegistryFriendlyByteBuf buf)
    {
        super.toBytes(buf);
        buf.writeInt(workOrder);
        buf.writeBoolean(join);
    }

    @Override
    protected void onExecute(final IPayloadContext ctxIn, final ServerPlayer player, final IColony colony, final BuildingBuilder building)
    {
        if (join)
        {
            building.startHelping(workOrder, player);
        }
        else
        {
            building.stopHelping(workOrder);
        }
    }
}
