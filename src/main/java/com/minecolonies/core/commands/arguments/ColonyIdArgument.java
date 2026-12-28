package com.minecolonies.core.commands.arguments;

import net.minecraft.server.level.ServerPlayer;
import com.mojang.brigadier.arguments.ArgumentType;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.util.constant.translation.CommandTranslationConstants;
import net.minecraft.server.players.NameAndId;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A command argument that can dynamically resolve to a colony id.
 */
public class ColonyIdArgument extends MultipleOptionsArgument<Integer>
{
    /**
     * The only instance, and its registered argument type (see {@link ModArgumentTypes}).
     */
    private static final ColonyIdArgument INSTANCE = new ColonyIdArgument();
    public static final SerializableArgument.Type<ColonyIdArgument> TYPE = SerializableArgument.singletonType(INSTANCE);

    private static final SimpleCommandExceptionType ERROR_UNKNOWN_PLAYER = new SimpleCommandExceptionType(Component.translatable("argument.player.unknown"));
    private static final SimpleCommandExceptionType ERROR_UNKNOWN_COLONY =
        new SimpleCommandExceptionType(Component.translatable("com.minecolonies.command.argument.colony.unknown"));

    private ColonyIdArgument()
    {
        super(List.of(new HereOption(), new MineOption(), new ColonyIdOption(), new PlayerUuidOption(), new PlayerNameOption()));
    }

    public static ArgumentType<OptionContainer<Integer>> id()
    {
        return INSTANCE.toBrigadier();
    }

    @Override
    public SerializableArgument.Type<ColonyIdArgument> type()
    {
        return TYPE;
    }

    /**
     * Resolve the actual argument value into a colony.
     *
     * @param context the command context.
     * @param name    the argument name.
     * @param report  report failure to the command source.
     * @return the colony, or null if there is no such colony.
     */
    @Nullable
    public static IColony tryGetColony(@NotNull final CommandContext<CommandSourceStack> context, @NotNull final String name, boolean report)
    {
        final int colonyId = getColonyId(context, name);

        final IColony colony = IColonyManager.getInstance().getColonyByWorld(colonyId, context.getSource().getLevel());
        if (colony == null)
        {
            if (report)
            {
                final Component message = Component.translatable(CommandTranslationConstants.COMMAND_COLONY_ID_NOT_FOUND, colonyId);
                context.getSource().sendFailure(message);
            }
            return null;
        }

        return colony;
    }

    /**
     * Resolve the actual argument value into a colony id.
     *
     * @param context the command context.
     * @param name    the argument name.
     * @return the colony id.
     * @throws RuntimeException if a colony id cannot be parsed from the given argument (this is already reported back).
     */
    public static int getColonyId(@NotNull final CommandContext<CommandSourceStack> context, @NotNull final String name)
    {
        try
        {
            return getValue(context, name);
        }
        catch (CommandSyntaxException e)
        {
            final Component message = ComponentUtils.fromMessage(e.getRawMessage());
            context.getSource().sendFailure(message);
            throw new RuntimeException(message.getString());
        }
    }

    /**
     * Resolve the actual argument value into a colony.
     *
     * @param context the command context.
     * @param name    the argument name.
     * @return the colony.
     * @throws RuntimeException if a colony id cannot be parsed from the given argument (this is already reported back).
     */
    @NotNull
    public static IColony getColony(@NotNull final CommandContext<CommandSourceStack> context, @NotNull final String name)
    {
        final int colonyId = getColonyId(context, name);

        final IColony colony = IColonyManager.getInstance().getColonyByWorld(colonyId, context.getSource().getLevel());
        if (colony == null)
        {
            final Component message = Component.translatable(CommandTranslationConstants.COMMAND_COLONY_ID_NOT_FOUND, colonyId);
            context.getSource().sendFailure(message);
            throw new RuntimeException(message.getString());
        }

        return colony;
    }

    /**
     * Find the colony of an already typed colony id argument while making suggestions, where only the player asking is known.
     *
     * @param context the suggestion context.
     * @param name    the name of the argument.
     * @return the colony, or null if there is none.
     */
    @Nullable
    public static IColony getColonyForSuggestions(@NotNull final CommandContext<? extends SuggestionContext> context, @NotNull final String name)
        throws CommandSyntaxException
    {
        if (context.getSource().entity() instanceof final ServerPlayer player)
        {
            final CommandSourceStack source = player.createCommandSourceStack();
            return IColonyManager.getInstance().getColonyByWorld(getValue(context, source, name), source.getLevel());
        }
        return null;
    }

    private static int resolveByOwner(@NotNull final CommandSourceStack source, @NotNull final UUID id) throws CommandSyntaxException
    {
        final IColony colony = IColonyManager.getInstance().getIColonyByOwner(source.getLevel(), id);
        if (colony == null)
        {
            throw ERROR_UNKNOWN_COLONY.create();
        }
        return colony.getID();
    }

    public static class HereOption implements ArgumentOption<Integer>
    {
        @Override
        public boolean matches(final String value)
        {
            return Objects.equals(value, "here");
        }

        @Override
        public Integer resolveValue(final CommandSourceStack source, final String value) throws CommandSyntaxException
        {
            final IColony colony = IColonyManager.getInstance().getIColony(source.getLevel(), BlockPos.containing(source.getPosition()));
            if (colony == null)
            {
                throw ERROR_UNKNOWN_COLONY.create();
            }
            return colony.getID();
        }

        @Override
        public void createSuggestions(final Level world, final SuggestionContext suggestionProvider, final SuggestionsBuilder builder)
        {
            builder.suggest("here", Component.translatable("com.minecolonies.command.argument.colony.here"));
        }
    }

    public static class MineOption implements ArgumentOption<Integer>
    {
        @Override
        public boolean matches(final String value)
        {
            return Objects.equals(value, "mine");
        }

        @Override
        public Integer resolveValue(final CommandSourceStack source, final String value) throws CommandSyntaxException
        {
            return resolveByOwner(source, source.getPlayerOrException().getGameProfile().id());
        }

        @Override
        public void createSuggestions(final Level world, final SuggestionContext suggestionProvider, final SuggestionsBuilder builder)
        {
            builder.suggest("mine", Component.translatable("com.minecolonies.command.argument.colony.mine"));
        }
    }

    public static class ColonyIdOption implements ArgumentOption<Integer>
    {
        @Override
        public boolean matches(final String value)
        {
            try
            {
                Integer.parseInt(value);
                return true;
            }
            catch (NumberFormatException e)
            {
                return false;
            }
        }

        @Override
        public Integer resolveValue(final CommandSourceStack source, final String value) throws CommandSyntaxException
        {
            return Integer.parseInt(value);
        }

        @Override
        public void createSuggestions(final Level world, final SuggestionContext suggestionProvider, final SuggestionsBuilder builder)
        {
            IColonyManager.getInstance().getIColonies(world).stream().map(IColony::getID).forEach(builder::suggest);
        }
    }

    public static class PlayerUuidOption implements ArgumentOption<Integer>
    {
        @Override
        public boolean matches(final String value)
        {
            try
            {
                UUID.fromString(value);
                return true;
            }
            catch (IllegalArgumentException e)
            {
                return false;
            }
        }

        @Override
        public Integer resolveValue(final CommandSourceStack source, final String value) throws CommandSyntaxException
        {
            return ColonyIdArgument.resolveByOwner(source, UUID.fromString(value));
        }

        @Override
        public void createSuggestions(final Level world, final SuggestionContext suggestionProvider, final SuggestionsBuilder builder)
        {
        }
    }

    public static class PlayerNameOption implements ArgumentOption<Integer>
    {
        @Override
        public boolean matches(final String value)
        {
            return true;
        }

        @Override
        public Integer resolveValue(final CommandSourceStack source, final String value) throws CommandSyntaxException
        {
            final Optional<NameAndId> profile = source.getServer().services().nameToIdCache().get(value);
            if (profile.isPresent())
            {
                return resolveByOwner(source, profile.get().id());
            }
            throw ERROR_UNKNOWN_PLAYER.create();
        }

        @Override
        public void createSuggestions(final Level world, final SuggestionContext suggestionProvider, final SuggestionsBuilder builder)
        {
            suggestionProvider.onlinePlayerNames().forEach(builder::suggest);
        }
    }
}
