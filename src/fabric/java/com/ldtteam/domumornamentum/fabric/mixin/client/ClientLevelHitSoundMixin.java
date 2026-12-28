package com.ldtteam.domumornamentum.fabric.mixin.client;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import com.ldtteam.domumornamentum.fabric.MaterialSoundTypes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hit sound while mining a materially textured block follows its material (NeoForge: positional {@code getSoundType} for the
 * block-cracking sound).
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelHitSoundMixin
{
    @WrapOperation(
        method = "playBreakingSound",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getSounds(Lnet/minecraft/world/level/LevelReader;)Lnet/minecraft/world/level/block/sounds/BlockSoundSet;")
    )
    private BlockSoundSet domum$materialHitSound(final BlockState state, final LevelReader reader, final Operation<BlockSoundSet> original, final BlockPos pos, final BlockState blockState)
    {
        return MaterialSoundTypes.get(original.call(state, reader), state, (ClientLevel) (Object) this, pos, null);
    }
}
