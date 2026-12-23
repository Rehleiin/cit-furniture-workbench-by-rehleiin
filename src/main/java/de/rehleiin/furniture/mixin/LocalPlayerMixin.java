package de.rehleiin.furniture.mixin;

import de.rehleiin.furniture.client.Placer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets the player point through the open parts of furniture. */
@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
    @Inject(method = "raycastHitResult", at = @At("RETURN"), cancellable = true)
    private void rehleiin_furniture$pointThroughGaps(float partialTicks, Entity camera, CallbackInfoReturnable<HitResult> info) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (camera == self) {
            HitResult hit = info.getReturnValue();
            HitResult refined = Placer.refine(self, partialTicks, hit);
            if (refined != hit) {
                info.setReturnValue(refined);
            }
        }
    }
}
