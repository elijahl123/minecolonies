package com.minecolonies.core.client.gui.panel;

import com.google.common.collect.ImmutableList;
import com.google.common.reflect.TypeToken;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import com.minecolonies.api.colony.requestsystem.manager.IRequestManager;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.MinimumStack;
import com.minecolonies.api.colony.requestsystem.token.IToken;
import com.minecolonies.api.util.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The requests of a colony, as the client knows them.
 */
public final class ColonyRequests
{
    private ColonyRequests()
    {
    }

    /**
     * The requests nobody in the colony can take care of, so that they wait for a player. The nearest come first.
     *
     * @param colony       the colony.
     * @param withOptional whether to include what the colony can go on without: minimum stocks and what a worker doesn't wait for.
     * @return the requests, each as the one that started it all.
     */
    public static Collection<IRequest<?>> waiting(final IColonyView colony, final boolean withOptional)
    {
        final IRequestManager requestManager = colony.getRequestManager();
        if (requestManager == null)
        {
            // The server hasn't sent it yet.
            return ImmutableList.of();
        }
        try
        {
            final Set<IToken<?>> tokens = new HashSet<>();
            tokens.addAll(requestManager.getPlayerResolver().getAllAssignedRequests());
            tokens.addAll(requestManager.getRetryingRequestResolver().getAllAssignedRequests());

            final Map<IToken<?>, IRequest<?>> requests = new LinkedHashMap<>();
            for (final IToken<?> token : tokens)
            {
                final IRequest<?> request = root(requestManager, token);
                if (request != null && (withOptional || !request.getType().equals(TypeToken.of(MinimumStack.class))))
                {
                    requests.putIfAbsent(request.getId(), request);
                }
            }

            if (!withOptional)
            {
                for (final ICitizenDataView citizen : colony.getCitizens().values())
                {
                    if (citizen.getJobView() != null)
                    {
                        requests.keySet().removeAll(citizen.getJobView().getAsyncRequests());
                    }
                }
            }
            return nearestFirst(requests.values());
        }
        catch (final Exception e)
        {
            Log.getLogger().warn("Exception trying to retrieve requests:", e);
            requestManager.reset();
            return ImmutableList.of();
        }
    }

    /**
     * Everything the buildings of a colony have asked for and not received yet. The nearest come first.
     *
     * @param colony the colony.
     * @return the requests.
     */
    public static Collection<IRequest<?>> all(final IColonyView colony)
    {
        final Map<IToken<?>, IRequest<?>> requests = new LinkedHashMap<>();
        for (final IBuildingView building : colony.getClientBuildingManager().getBuildings().values())
        {
            for (final Collection<IToken<?>> tokens : building.getOpenRequestsByCitizen().values())
            {
                for (final IToken<?> token : tokens)
                {
                    final IRequest<?> request = colony.getRequestManager().getRequestForToken(token);
                    if (request != null)
                    {
                        requests.putIfAbsent(request.getId(), request);
                    }
                }
            }
        }
        return nearestFirst(requests.values());
    }

    @Nullable
    private static IRequest<?> root(final IRequestManager requestManager, final IToken<?> token)
    {
        IRequest<?> request = requestManager.getRequestForToken(token);
        while (request != null && request.hasParent())
        {
            request = requestManager.getRequestForToken(request.getParent());
        }
        return request;
    }

    private static Collection<IRequest<?>> nearestFirst(final Collection<IRequest<?>> requests)
    {
        final BlockPos player = Minecraft.getInstance().player.blockPosition();
        final List<IRequest<?>> sorted = new ArrayList<>(requests);
        sorted.sort(Comparator.comparing((IRequest<?> request) -> request.getRequester().getLocation().getInDimensionLocation().distSqr(player))
            .thenComparingInt(request -> request.getId().hashCode()));
        return ImmutableList.copyOf(sorted);
    }
}
