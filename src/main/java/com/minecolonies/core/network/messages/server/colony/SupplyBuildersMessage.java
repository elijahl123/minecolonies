package com.minecolonies.core.network.messages.server.colony;

import com.ldtteam.common.network.PlayMessageType;
import com.ldtteam.shim.neoforge.network.handling.IPayloadContext;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.CreativeSupply;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.network.messages.server.AbstractColonyServerMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;

import java.util.List;

import static com.minecolonies.api.util.constant.TranslationConstants.*;

/**
 * A creative mode player gives one or all builders the materials of their projects.
 */
public class SupplyBuildersMessage extends AbstractColonyServerMessage
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forServer(Constants.MOD_ID, "supply_builders", SupplyBuildersMessage::new);

    /**
     * The hut, or {@link BlockPos#ZERO} for all builder's huts.
     */
    private final BlockPos hut;

    /**
     * Create the message.
     *
     * @param colony the colony.
     * @param hut    the position of the builder's hut, or {@link BlockPos#ZERO} for all of them.
     */
    public SupplyBuildersMessage(@NotNull final IColony colony, @NotNull final BlockPos hut)
    {
        super(TYPE, colony);
        this.hut = hut;
    }

    protected SupplyBuildersMessage(final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        hut = buf.readBlockPos();
    }

    @Override
    protected void toBytes(@NotNull final RegistryFriendlyByteBuf buf)
    {
        super.toBytes(buf);
        buf.writeBlockPos(hut);
    }

    @Override
    protected void onExecute(final IPayloadContext ctxIn, final ServerPlayer player, final IColony colony)
    {
        if (!player.isCreative())
        {
            MessageUtils.format(PANEL_CREATIVE_ONLY).sendTo(player);
            return;
        }

        final List<BuildingBuilder> huts =
            CreativeSupply.builderHuts(colony).stream().filter(building -> hut.equals(BlockPos.ZERO) || building.getPosition().equals(hut)).toList();
        if (huts.isEmpty())
        {
            MessageUtils.format(PANEL_NO_BUILDER).sendTo(player);
            return;
        }

        int full = 0;
        for (final BuildingBuilder building : huts)
        {
            if (!CreativeSupply.supply(building, true))
            {
                full++;
            }
        }
        MessageUtils.format(full == 0 ? PANEL_SUPPLIED : PANEL_SUPPLIED_PARTLY, huts.size(), full).sendTo(player);
    }
}
