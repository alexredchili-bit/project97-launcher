package plz.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Clothing;

@Mixin(targets = "zombie.core.skinnedmodel.model.WorldItemAtlas$ItemParams")
abstract class WorldItemAtlas_ItemParamsMixin {
    @Inject(method = "init(Lzombie/inventory/InventoryItem;Z)Z", at = @At("HEAD"), cancellable = true)
    private void plz$skipClothingWithoutVisual(InventoryItem item, boolean bHighRes, CallbackInfoReturnable<Boolean> cir) {
        if (plz$clothingWithoutVisual(item)) {
            cir.setReturnValue(false);
        }
    }

    @Unique
    private static boolean plz$clothingWithoutVisual(InventoryItem item) {
        return (item instanceof Clothing || item.getClothingItem() != null) && item.getVisual() == null;
    }
}
