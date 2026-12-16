package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.inventory.types.Food;
import zombie.iso.IsoObject;

@Mixin(Food.class)
abstract class FoodMixin {
    // PLZ: hunger scales a food's weight, so a spent spice left with positive hunger weighed less than nothing.
    @Inject(method = "getActualWeight", at = @At("RETURN"), cancellable = true)
    private void plz$neverNegativeWeight(CallbackInfoReturnable<Float> cir) {
        if (cir.getReturnValueF() < 0.0F) {
            cir.setReturnValue(0.0F);
        }
    }

    // PLZ: a fridge-typed container with no parent threw here and aborted every later item in IsoCell.ProcessItems.
    @WrapOperation(method = "updateAge(Z)V", at = @At(value = "INVOKE", target = "Lzombie/iso/IsoObject;isUnplugged()Z"))
    private boolean plz$parentlessFridgeIsPlugged(IsoObject parent, Operation<Boolean> original) {
        return parent != null && original.call(parent);
    }
}
