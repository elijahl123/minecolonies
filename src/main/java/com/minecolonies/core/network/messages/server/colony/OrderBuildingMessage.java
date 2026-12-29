package com.minecolonies.core.network.messages.server.colony;

import com.ldtteam.common.network.PlayMessageType;
import com.ldtteam.shim.neoforge.network.handling.IPayloadContext;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.network.messages.server.AbstractColonyServerMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;

import static com.minecolonies.api.util.constant.TranslationConstants.PANEL_ADVICE_ORDERED;

/**
 * Orders the next level of a building, from anywhere in the colony. Any builder may take care of it.
 */
public class OrderBuildingMessage extends AbstractColonyServerMessage
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forServer(Constants.MOD_ID, "order_building", OrderBuildingMessage::new);

    /**
     * Where the building is.
     */
    private final BlockPos pos;

    /**
     * The level the player saw it would get, so that a second click doesn't order one more.
     */
    private final int level;

    /**
     * Create the message.
     *
     * @param colony the colony.
     * @param pos    the position of the building.
     * @param level  the level it should get.
     */
    public OrderBuildingMessage(@NotNull final IColony colony, @NotNull final BlockPos pos, final int level)
    {
        super(TYPE, colony);
        this.pos = pos;
        this.level = level;
    }

    protected OrderBuildingMessage(final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        pos = buf.readBlockPos();
        level = buf.readInt();
    }

    @Override
    protected void toBytes(@NotNull final RegistryFriendlyByteBuf buf)
    {
        super.toBytes(buf);
        buf.writeBlockPos(pos);
        buf.writeInt(level);
    }

    @Override
    protected void onExecute(final IPayloadContext ctxIn, final ServerPlayer player, final IColony colony)
    {
        final IBuilding building = colony.getServerBuildingManager().getBuilding(pos);
        if (building == null || building.getBuildingLevel() + 1 != level)
        {
            return;
        }
        if (building.isPendingConstruction())
        {
            MessageUtils.format(PANEL_ADVICE_ORDERED).sendTo(player);
            return;
        }
        building.requestUpgrade(player, BlockPos.ZERO);
    }
}
