package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.core.skinnedmodel.population.ClothingItem;
import zombie.core.skinnedmodel.population.ClothingItemAssetManager;
import zombie.core.skinnedmodel.population.OutfitManager;

@Mixin(ClothingItemAssetManager.class)
abstract class ClothingItemAssetManagerMixin {
    // Joining a server rebuilds the outfit list while clothing files may still be coming in.
    @WrapWithCondition(
        method = "onStateChanged",
        at = @At(
            value = "INVOKE",
            target = "Lzombie/core/skinnedmodel/population/OutfitManager;onClothingItemStateChanged(Lzombie/core/skinnedmodel/population/ClothingItem;)V"
        )
    )
    private boolean plz$outfitsReady(OutfitManager outfits, ClothingItem item) {
        return outfits != null;
    }
}
