package com.ldtteam.domumornamentum.fabric.mixin;

import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import com.ldtteam.domumornamentum.fabric.MaterialSoundTypes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Horses override {@code playStepSound}; the looked up state is the block walked on, or the snow on top of it.
 */
@Mixin(AbstractHorse.class)
public abstract class AbstractHorseStepSoundMixin
{
    @WrapOperation(
        method = "playStepSound",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getSoundsAsHolder(Lnet/minecraft/world/level/LevelReader;)Ljava/util/Optional;")
    )
    private Optional<Holder<BlockSoundSet>> domum$materialStepSound(final BlockState state, final LevelReader reader, final Operation<Optional<Holder<BlockSoundSet>>> original, final BlockPos pos, final BlockState blockState)
    {
        final AbstractHorse self = (AbstractHorse) (Object) this;
        return MaterialSoundTypes.getHolder(original.call(state, reader), state, self.level(), pos, self);
    }
}
