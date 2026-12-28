package com.minecolonies.core.commands.arguments;

import com.minecolonies.core.commands.colonycommands.CommandDeleteColony;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import static com.minecolonies.api.util.constant.Constants.MOD_ID;

/**
 * This class handles registration for custom argument types.
 * FABRIC-PORT: registered directly in the vanilla registry (NeoForge used ArgumentTypeInfos#registerByClass).
 */
public class ModArgumentTypes
{
    private static boolean registered = false;

    /**
     * Register all custom argument types. Called once from the mod constructor.
     */
    public static void register()
    {
        if (registered)
        {
            return;
        }
        registered = true;

        register("colony_id", ColonyIdArgument.TYPE);
        register("multi_colony_id", MultiColonyIdArgument.TYPE);
        register("delete_buildings", CommandDeleteColony.DeleteBuildingsArgumentType.TYPE);
    }

    private static void register(final String name, final SerializableArgument.Type<?> type)
    {
        Registry.register(BuiltInRegistries.COMMAND_ARGUMENT_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, name), type);
    }
}
