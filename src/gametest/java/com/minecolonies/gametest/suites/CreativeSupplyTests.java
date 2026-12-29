package com.minecolonies.gametest.suites;

import com.ldtteam.common.network.PlayMessageType;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.ModBuildings;
import com.minecolonies.api.colony.requestsystem.request.IRequest;
import com.minecolonies.api.colony.requestsystem.requestable.IDeliverable;
import com.minecolonies.api.colony.requestsystem.requestable.Stack;
import com.minecolonies.api.colony.requestsystem.requestable.Tool;
import com.minecolonies.api.colony.workorders.IBuilderWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.api.util.ItemStackUtils;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingBuilder;
import com.minecolonies.core.colony.buildings.workerbuildings.BuildingTownHall;
import com.minecolonies.core.network.messages.server.AbstractColonyServerMessage;
import com.minecolonies.core.network.messages.server.colony.FulfillRequestMessage;
import com.minecolonies.core.network.messages.server.colony.SupplyBuildersMessage;
import com.minecolonies.gametest.framework.ColonyFixture;
import com.minecolonies.gametest.framework.TestFlow;
import com.minecolonies.gametest.suites.construction.ConstructionSupport;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Materials out of nothing for builders in creative mode, and requests fulfilled from the colony panel.
 */
public class CreativeSupplyTests
{
    private static final BlockPos HUT  = new BlockPos(16, ColonyFixture.GROUND_Y, 16);
    private static final BlockPos SITE = new BlockPos(48, ColonyFixture.GROUND_Y, 48);

    /**
     * Ticks in which the automatic supply would have acted several times.
     */
    private static final int WHILE = 200;

    /**
     * A hut with a builder, empty but for what a test puts in, and a residence to build.
     */
    private static final class Site
    {
        private final ColonyFixture fixture;
        private IColony           colony;
        private BuildingBuilder   hut;
        private ICitizenData      builder;
        private IBuilding         target;
        private Blueprint         blueprint;
        private IBuilderWorkOrder order;

        private Site(final GameTestHelper helper)
        {
            this.fixture = ColonyFixture.create(helper);
        }

        private void setUp()
        {
            colony = fixture.createColony();
            fixture.setMoveIn(false);
            hut = (BuildingBuilder) fixture.placeBuilding(ModBuildings.builder.get(), 1, HUT);
            target = ConstructionSupport.placeHutForConstruction(fixture, ModBuildings.home.get(), SITE);
            blueprint = ConstructionSupport.blueprint(fixture.level(), ConstructionSupport.subPath("residence1"));
            builder = fixture.spawnCitizen(40, hut, null);
            order = (IBuilderWorkOrder) fixture.addWorkOrder(WorkOrderType.BUILD, target);
        }

        private void turnOnAutoSupply()
        {
            colony.getSettings().getSetting(BuildingTownHall.CREATIVE_SUPPLY).trigger();
        }

        private int items()
        {
            return fixture.countItems(hut, stack -> true);
        }

        private List<IRequest<?>> requests()
        {
            final List<IRequest<?>> requests = new ArrayList<>(hut.getOpenRequests(-1));
            requests.addAll(hut.getOpenRequests(builder.getId()));
            return requests;
        }

        /**
         * Share of the materials the project still needs that is in the hut or with the builder.
         */
        private boolean hasAllMaterials()
        {
            return !hut.getNeededResources().isEmpty() && hut.getNeededResources().values().stream().allMatch(resource ->
                fixture.countItems(hut, stack -> ItemStackUtils.compareItemStacksIgnoreStackSize(stack, resource.getItemStack())) >= resource.getAmount());
        }

        private String describe()
        {
            return requests().stream().map(request -> request.getState() + " " + request.getShortDisplayString().getString()).toList()
                + ", items in the hut " + items() + ", needed " + hut.getNeededResources().size() + " kinds, "
                + ConstructionSupport.describeBuilder(hut, builder);
        }

        private TestFlow finish(final TestFlow flow)
        {
            return flow.awaitUntil("work order done and removed", 40000, () -> colony.getWorkManager().getWorkOrder(order.getID()) == null, this::describe)
                .check("residence is level 1", () -> colony.getServerBuildingManager().getBuilding(target.getPosition()).getBuildingLevel() == 1, () -> "not")
                .check("world matches the blueprint", () -> ConstructionSupport.mismatches(fixture.level(), blueprint, target.getPosition(), 10).isEmpty(),
                    () -> String.join("; ", ConstructionSupport.mismatches(fixture.level(), blueprint, target.getPosition(), 10)));
        }
    }

    /**
     * Sends a message the way the network does: written to a buffer, read again, and run for the player.
     */
    private static <T extends AbstractColonyServerMessage> void send(final T message, final PlayMessageType<?> type, final ServerPlayer player)
    {
        try
        {
            final RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), player.level().registryAccess());
            final Method toBytes = message.getClass().getDeclaredMethod("toBytes", RegistryFriendlyByteBuf.class);
            toBytes.setAccessible(true);
            toBytes.invoke(message, buf);
            final Constructor<?> constructor = message.getClass().getDeclaredConstructor(RegistryFriendlyByteBuf.class, PlayMessageType.class);
            constructor.setAccessible(true);
            final AbstractColonyServerMessage received = (AbstractColonyServerMessage) constructor.newInstance(buf, type);
            if (buf.isReadable())
            {
                throw new IllegalStateException(buf.readableBytes() + " bytes were not read");
            }
            received.onExecute(null, player);
        }
        catch (final ReflectiveOperationException e)
        {
            throw new IllegalStateException("Could not send " + message.getClass().getSimpleName(), e);
        }
    }

    /**
     * An empty hut, a builder without tools, and the automatic supply: the residence gets built, and nobody carries anything.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 42000, skyAccess = true)
    public void supply01_builtWithoutMaterials(final GameTestHelper helper)
    {
        final Site site = new Site(helper);
        site.finish(site.fixture.flow().run("set up", () -> {
            site.setUp();
            site.fixture.addOwnerToPlayerLists();
            site.turnOnAutoSupply();
        })).check("the hut isn't flooded", () -> site.items() < 27 * 64, () -> site.items() + " items").succeed();
    }

    /**
     * Nothing comes out of nothing while the setting is off, or while nobody around is in creative mode.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 8000, skyAccess = true)
    public void supply02_onlyInCreativeMode(final GameTestHelper helper)
    {
        final Site site = new Site(helper);
        site.fixture.flow()
            .run("set up", () -> {
                site.setUp();
                site.fixture.addOwnerToPlayerLists();
            })
            .awaitUntil("the builder asks for something", 3000, () -> !site.requests().isEmpty(), site::describe)
            .idle(WHILE)
            .check("setting off: nothing arrived", () -> site.items() == 0 && !site.requests().isEmpty(), site::describe)
            .run("setting on, but survival mode", () -> {
                site.fixture.owner().setGameMode(GameType.SURVIVAL);
                site.turnOnAutoSupply();
            })
            .check("really in survival mode", () -> !site.fixture.owner().isCreative(), () -> "creative")
            .idle(WHILE)
            .check("survival mode: nothing arrived", () -> site.items() == 0 && !site.requests().isEmpty(), site::describe)
            .run("creative mode", () -> site.fixture.owner().setGameMode(GameType.CREATIVE))
            .awaitUntil("creative mode: items arrive", 200, () -> site.items() > 0, site::describe)
            .succeed();
    }

    /**
     * The Supply button: refused in survival mode, in creative mode the hut gets everything the project needs at once, and no more the second time.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 8000, skyAccess = true)
    public void supply03_button(final GameTestHelper helper)
    {
        final Site site = new Site(helper);
        final int[] before = new int[1];
        site.fixture.flow()
            .run("set up", site::setUp)
            .awaitUntil("the builder knows what it needs", 3000, () -> !site.hut.getNeededResources().isEmpty(), site::describe)
            .run("survival mode", () -> {
                site.fixture.owner().setGameMode(GameType.SURVIVAL);
                send(new SupplyBuildersMessage(site.colony, site.hut.getPosition()), SupplyBuildersMessage.TYPE, site.fixture.owner());
            })
            .check("refused", () -> site.items() == 0, site::describe)
            .run("a stranger in creative mode", () ->
                send(new SupplyBuildersMessage(site.colony, BlockPos.ZERO), SupplyBuildersMessage.TYPE, site.fixture.fakePlayer("Stranger", GameType.CREATIVE)))
            .check("refused", () -> site.items() == 0, site::describe)
            .run("creative mode", () -> {
                site.fixture.owner().setGameMode(GameType.CREATIVE);
                send(new SupplyBuildersMessage(site.colony, BlockPos.ZERO), SupplyBuildersMessage.TYPE, site.fixture.owner());
                before[0] = site.items();
            })
            .check("the hut has everything", site::hasAllMaterials, site::describe)
            .check("requests are answered", () -> site.requests().stream().noneMatch(request -> request.getRequest() instanceof Stack), site::describe)
            .run("again", () -> send(new SupplyBuildersMessage(site.colony, site.hut.getPosition()), SupplyBuildersMessage.TYPE, site.fixture.owner()))
            .check("nothing twice", () -> site.items() == before[0], () -> before[0] + " items, then " + site.items())
            .succeed();
    }

    /**
     * The Fulfill button: in survival mode it takes the items out of the player's inventory, in creative mode it makes them. The builder then
     * gets a tool that its hut allows.
     */
    @GameTest(environment = ColonyFixture.COLONY_ENVIRONMENT, structure = ColonyFixture.ARENA, maxTicks = 18000, skyAccess = true)
    public void supply04_fulfillRequests(final GameTestHelper helper)
    {
        final Site site = new Site(helper);
        final IRequest<?>[] request = new IRequest<?>[1];
        final int[] kept = new int[1];
        site.fixture.flow()
            .run("set up", site::setUp)
            .awaitUntil("the builder asks for a tool", 3000, () -> tool(site) != null, site::describe)
            .run("survival mode, wrong items", () -> {
                site.fixture.owner().setGameMode(GameType.SURVIVAL);
                site.fixture.owner().getInventory().setItem(3, new ItemStack(Items.DIRT, 10));
                request[0] = tool(site);
                send(new FulfillRequestMessage(site.colony, request[0].getId()), FulfillRequestMessage.TYPE, site.fixture.owner());
            })
            .check("nothing happened", () -> site.items() == 0 && site.fixture.owner().getInventory().getItem(3).getCount() == 10 && tool(site) != null, site::describe)
            .run("survival mode, the right tool", () -> {
                site.fixture.owner().getInventory().setItem(5, exampleOf(request[0]).copyWithCount(1));
                send(new FulfillRequestMessage(site.colony, request[0].getId()), FulfillRequestMessage.TYPE, site.fixture.owner());
            })
            .check("the tool went from the player to the hut", () -> site.fixture.owner().getInventory().getItem(5).isEmpty() && site.items() == 1, site::describe)
            .check("the request is answered", () -> site.requests().stream().noneMatch(open -> open.getId().equals(request[0].getId())), site::describe)
            .awaitUntil("the builder has it", 3000, () -> hasTool(site, request[0]), site::describe)
            .awaitUntil("the builder asks for the next thing", 10000, () -> !site.requests().isEmpty(), site::describe)
            .run("creative mode, all requests", () -> {
                site.fixture.owner().setGameMode(GameType.CREATIVE);
                kept[0] = site.items();
                send(new FulfillRequestMessage(site.colony, null), FulfillRequestMessage.TYPE, site.fixture.owner());
            })
            .check("all are answered", () -> site.requests().isEmpty() && site.items() > kept[0], site::describe)
            .check("the player kept the rest", () -> site.fixture.owner().getInventory().getItem(3).getCount() == 10, site::describe)
            .succeed();
    }

    private static IRequest<?> tool(final Site site)
    {
        return site.requests().stream().filter(request -> request.getRequest() instanceof Tool).findFirst().orElse(null);
    }

    private static ItemStack exampleOf(final IRequest<?> request)
    {
        return request.getDisplayStacks().stream().filter(((IDeliverable) request.getRequest())::matches).min(Comparator.comparing(ItemStack::toString)).orElseThrow();
    }

    private static boolean hasTool(final Site site, final IRequest<?> request)
    {
        for (int slot = 0; slot < site.builder.getInventory().getSlots(); slot++)
        {
            if (((IDeliverable) request.getRequest()).matches(site.builder.getInventory().getStackInSlot(slot)))
            {
                return true;
            }
        }
        return false;
    }
}
