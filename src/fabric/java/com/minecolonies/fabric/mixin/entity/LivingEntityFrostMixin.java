package com.minecolonies.fabric.mixin.entity;

import com.minecolonies.api.entity.other.AbstractFastMinecoloniesEntity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Citizens and raiders are not slowed down by powder snow. Up to 26.3 they overrode {@code tryAddFrost}/{@code removeFrost}, which 26.4
 * merged into one private method.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityFrostMixin
{
    @Inject(method = "updateFrozenEffectMovementSpeedPenalty", at = @At("HEAD"), cancellable = true)
    private void minecolonies$noFrostSlowdown(final CallbackInfo ci)
    {
        if ((Object) this instanceof AbstractFastMinecoloniesEntity)
        {
            ci.cancel();
        }
    }
}
