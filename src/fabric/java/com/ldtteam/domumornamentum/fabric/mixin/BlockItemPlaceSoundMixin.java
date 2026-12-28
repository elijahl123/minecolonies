package com.ldtteam.domumornamentum.fabric.mixin;

import net.minecraft.world.level.block.sounds.BlockSoundSet;
import com.ldtteam.domumornamentum.fabric.MaterialSoundTypes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Place sound (event, volume and pitch) of materially textured blocks follows their material (NeoForge: positional
 * {@code getSoundType} in {@code BlockItem#place}).
 */
@Mixin(BlockItem.class)
public abstract class BlockItemPlaceSoundMixin
{
    @WrapOperation(
        method = "place",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getSounds(Lnet/minecraft/world/level/LevelReader;)Lnet/minecraft/world/level/block/sounds/BlockSoundSet;")
    )
    private BlockSoundSet domum$materialPlaceSoundType(
        final BlockState state,
        final LevelReader reader,
        final Operation<BlockSoundSet> original,
        @Local final Level level,
        @Local final BlockPos pos,
        @Local final Player player)
    {
        return MaterialSoundTypes.get(original.call(state, reader), state, level, pos, player);
    }
}
