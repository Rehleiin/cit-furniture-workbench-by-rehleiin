package de.rehleiin.furniture.mixin;

import de.rehleiin.furniture.Sleeping;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets players lie on the mattress of a bed that is no block. */
@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
    @Inject(method = "setPosToBed(DLnet/minecraft/core/BlockPos;)V", at = @At("TAIL"))
    private void rehleiin_furniture$lieOnFurniture(double height, BlockPos pos, CallbackInfo info) {
        Sleeping.settle((LivingEntity) (Object) this, pos);
    }

    /** There is no block below the sleeper, so it would fall through the bed. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void rehleiin_furniture$stayInBed(CallbackInfo info) {
        LivingEntity self = (LivingEntity) (Object) this;
        self.getSleepingPos().ifPresent(pos -> Sleeping.settle(self, pos));
    }

    /** Other players only learn where somebody sleeps, and look for a bed block there. */
    @Inject(method = "setPosToBed(Lnet/minecraft/core/BlockPos;)Z", at = @At("HEAD"), cancellable = true)
    private void rehleiin_furniture$findFurniture(BlockPos pos, CallbackInfoReturnable<Boolean> info) {
        if (Sleeping.settle((LivingEntity) (Object) this, pos)) {
            info.setReturnValue(true);
        }
    }
}
