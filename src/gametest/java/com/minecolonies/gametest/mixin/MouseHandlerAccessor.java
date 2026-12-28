package com.minecolonies.gametest.mixin;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The game's cursor position in window pixels and the mouse button held down (vanilla has no getters for them since 26.4).
 */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor
{
    @Accessor("xpos")
    double minecoloniesGametest$getXpos();

    @Accessor("ypos")
    double minecoloniesGametest$getYpos();

    @Nullable
    @Accessor("activeButton")
    MouseButtonInfo minecoloniesGametest$getActiveButton();
}
