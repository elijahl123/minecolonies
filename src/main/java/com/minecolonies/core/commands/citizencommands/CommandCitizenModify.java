package com.minecolonies.core.commands.citizencommands;

import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.commands.suggestions.SuggestionContext;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.util.Log;
import com.minecolonies.api.util.constant.translation.CommandTranslationConstants;
import com.minecolonies.core.MineColonies;
import com.minecolonies.core.commands.arguments.ColonyIdArgument;
import com.minecolonies.core.commands.commandTypes.IMCColonyOfficerCommand;
import com.minecolonies.core.commands.commandTypes.IMCCommand;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import static com.minecolonies.api.colony.ICitizenData.MAX_SATURATION;
import static com.minecolonies.core.commands.CommandArgumentNames.CITIZENID_ARG;
import static com.minecolonies.core.commands.CommandArgumentNames.COLONYID_ARG;

/**
 * Allows modifying citizen data for test purposes.
 */
public class CommandCitizenModify implements IMCColonyOfficerCommand
{
    private static final String VALUE_ARG = "value";

    @Override
    public int onExecute(@NotNull final CommandContext<CommandSourceStack> context)
    {
        return 0;
    }

    @NotNull
    @Override
    public String getName()
    {
        return "modify";
    }

    @NotNull
    @Override
    public LiteralArgumentBuilder<CommandSourceStack> build()
    {
        return IMCCommand.newLiteral(getName())
                .then(IMCCommand.newArgument(COLONYID_ARG, ColonyIdArgument.id())
                .then(IMCCommand.newArgument(CITIZENID_ARG, IntegerArgument.integer(1))
                    .then(IMCCommand.newLiteral("saturation")
                        .then(IMCCommand.newLiteral("=")
                            .then(IMCCommand.newArgument(VALUE_ARG, DoubleArgument.doubleArg(0, MAX_SATURATION))
                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(List.of("0.0", String.valueOf(MAX_SATURATION)), builder)))
                                .executes(ctx -> adjust(ctx, citizen -> citizen.setSaturation(DoubleArgument.getDouble(ctx, VALUE_ARG)),
                                    citizen -> String.valueOf(citizen.getSaturation())))))
                        .then(IMCCommand.newLiteral("+")
                            .then(IMCCommand.newArgument(VALUE_ARG, DoubleArgument.doubleArg(0, MAX_SATURATION))
                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(List.of("1.0"), builder)))
                                .executes(ctx -> adjust(ctx, citizen -> citizen.increaseSaturation(DoubleArgument.getDouble(ctx, VALUE_ARG)),
                                    citizen -> String.valueOf(citizen.getSaturation())))))
                        .then(IMCCommand.newLiteral("-")
                            .then(IMCCommand.newArgument(VALUE_ARG, DoubleArgument.doubleArg(0, MAX_SATURATION))
                                .suggests(SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(List.of("1.0"), builder)))
                                .executes(ctx -> adjust(ctx, citizen -> citizen.decreaseSaturation(DoubleArgument.getDouble(ctx, VALUE_ARG)),
                                    citizen -> String.valueOf(citizen.getSaturation())))))
                    )));
    }

    private int adjust(
        @NotNull final CommandContext<CommandSourceStack> context,
        @NotNull final Consumer<ICitizenData> action,
        @NotNull final Function<ICitizenData, String> valueProvider)
    {
        return execute(context, citizen ->
        {
            action.accept(citizen);

            final String type = context.getNodes().get(5).getNode().getName();
            final String value = valueProvider.apply(citizen);
            context.getSource().sendSuccess(() -> Component.translatable(CommandTranslationConstants.COMMAND_CITIZEN_MODIFY_SUCCESS, type, citizen.getName(), value), true);
            return 0;
        });
    }

    private int execute(
        @NotNull final CommandContext<CommandSourceStack> context,
        @NotNull final ToIntFunction<ICitizenData> action)
    {
        try
        {
            if (!checkPreCondition(context))
            {
                return 0;
            }

            if (!IMCCommand.hasOpPermission(context.getSource()) && !MineColonies.getConfig().getServer().canPlayerUseModifyCitizensCommand.get())
            {
                context.getSource().sendSuccess(() -> Component.translatable(CommandTranslationConstants.COMMAND_DISABLED_IN_CONFIG), true);
                return 0;
            }

            if (((com.minecolonies.fabric.mixin.misc.CommandSourceStackAccessor) context.getSource()).minecolonies$getSource() instanceof MinecraftServer)
            {
                // server console allowed
            }
            else if (context.getSource().isPlayer() && context.getSource().getPlayer().isCreative())
            {
                // creative mode allowed (if passed above checks)
            }
            else
            {
                context.getSource().sendSuccess(() -> Component.translatable(CommandTranslationConstants.COMMAND_REQUIRES_CREATIVE), true);
                return 0;
            }

            final IColony colony = ColonyIdArgument.getColony(context, COLONYID_ARG);
            final ICitizenData citizenData = colony.getCitizenManager().getCivilian(IntegerArgument.getInteger(context, CITIZENID_ARG));
            if (citizenData == null)
            {
                context.getSource().sendSuccess(() -> Component.translatable(CommandTranslationConstants.COMMAND_CITIZEN_NOT_FOUND), true);
                return 0;
            }

            return action.applyAsInt(citizenData);
        }
        catch (Throwable e)
        {
            Log.getLogger().warn("Error during running command:", e);
            return 0;
        }
    }
}
