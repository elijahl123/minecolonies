package com.ldtteam.domumornamentum.fabric.mixin;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import com.ldtteam.domumornamentum.fabric.MaterialSoundTypes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Step sound of materially textured blocks follows their material (NeoForge: positional {@code getSoundType} in
 * {@code Entity#playStepSound}).
 */
@Mixin(Entity.class)
public abstract class EntityStepSoundMixin
{
    @WrapOperation(
        method = "playStepSound",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getSounds(Lnet/minecraft/world/level/LevelReader;)Lnet/minecraft/world/level/block/sounds/BlockSoundSet;")
    )
    private BlockSoundSet domum$materialStepSound(final BlockState state, final LevelReader reader, final Operation<BlockSoundSet> original, final BlockPos pos, final BlockState blockState)
    {
        final Entity self = (Entity) (Object) this;
        return MaterialSoundTypes.get(original.call(state, reader), state, self.level(), pos, self);
    }
}
