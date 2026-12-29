package com.minecolonies.core.network.messages.server.colony;

import com.ldtteam.common.network.PlayMessageType;
import com.ldtteam.shim.neoforge.network.handling.IPayloadContext;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.requestsystem.StandardFactoryController;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.MessageUtils;
import com.minecolonies.api.util.constant.Constants;
import com.minecolonies.core.colony.CreativeSupply;
import com.minecolonies.core.network.messages.server.AbstractColonyServerMessage;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static com.minecolonies.api.util.constant.TranslationConstants.*;

/**
 * A player answers a request from anywhere in the colony. In creative mode this may also be all requests that wait for a player.
 */
public class FulfillRequestMessage extends AbstractColonyServerMessage
{
    public static final PlayMessageType<?> TYPE = PlayMessageType.forServer(Constants.MOD_ID, "fulfill_request", FulfillRequestMessage::new);

    /**
     * The request, or null for all that wait for a player.
     */
    @Nullable
    private final IToken<?> token;

    /**
     * Create the message.
     *
     * @param colony the colony.
     * @param token  the request, or null for all that wait for a player.
     */
    public FulfillRequestMessage(@NotNull final IColony colony, @Nullable final IToken<?> token)
    {
        super(TYPE, colony);
        this.token = token;
    }

    protected FulfillRequestMessage(final RegistryFriendlyByteBuf buf, final PlayMessageType<?> type)
    {
        super(buf, type);
        token = buf.readBoolean() ? StandardFactoryController.getInstance().deserialize(buf) : null;
    }

    @Override
    protected void toBytes(@NotNull final RegistryFriendlyByteBuf buf)
    {
        super.toBytes(buf);
        buf.writeBoolean(token != null);
        if (token != null)
        {
            StandardFactoryController.getInstance().serialize(buf, token);
        }
    }

    @Override
    protected void onExecute(final IPayloadContext ctxIn, final ServerPlayer player, final IColony colony)
    {
        if (token != null)
        {
            switch (CreativeSupply.fulfill(player, colony, token))
            {
                case NOT_OPEN -> MessageUtils.format(PANEL_REQUEST_NOT_OPEN).sendTo(player);
                case NO_ITEMS -> MessageUtils.format(PANEL_REQUEST_NO_ITEMS).sendTo(player);
                case FULL -> MessageUtils.format(PANEL_REQUEST_FULL).sendTo(player);
                case DONE ->
                {
                    // The request leaves the list, that says it all.
                }
            }
            return;
        }

        if (!player.isCreative())
        {
            MessageUtils.format(PANEL_CREATIVE_ONLY).sendTo(player);
            return;
        }

        int done = 0;
        for (final IToken<?> waiting : CreativeSupply.waitingRequests(colony))
        {
            if (CreativeSupply.fulfill(player, colony, waiting) == CreativeSupply.Result.DONE)
            {
                done++;
            }
        }
        MessageUtils.format(PANEL_REQUESTS_DONE, done).sendTo(player);
    }
}
