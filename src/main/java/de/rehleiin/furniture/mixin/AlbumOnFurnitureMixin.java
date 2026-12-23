package de.rehleiin.furniture.mixin;

import de.rehleiin.furniture.PieceEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Albums and standing photos fall when there is no block below them. Furniture holds them, too. */
@Pseudo
@Mixin(targets = "de.rehleiin.realcameraalbum.StandingEntity")
abstract class AlbumOnFurnitureMixin extends Entity {
    private AlbumOnFurnitureMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Inject(method = "isSupported", at = @At("HEAD"), cancellable = true, require = 0)
    private void rehleiin_furniture$standOnFurniture(CallbackInfoReturnable<Boolean> info) {
        if (!level().getEntitiesOfClass(PieceEntity.class, getBoundingBox().inflate(0.0, 0.05, 0.0)).isEmpty()) {
            info.setReturnValue(true);
        }
    }

    /** The box of a shelf is no reason why nothing fits into it. */
    @Inject(method = "hasRoom", at = @At("HEAD"), cancellable = true, require = 0)
    private void rehleiin_furniture$fitIntoFurniture(CallbackInfoReturnable<Boolean> info) {
        if (!level().getEntitiesOfClass(PieceEntity.class, getBoundingBox()).isEmpty()
                && level().noBlockCollision(this, getBoundingBox().deflate(0.0625))) {
            info.setReturnValue(true);
        }
    }
}
