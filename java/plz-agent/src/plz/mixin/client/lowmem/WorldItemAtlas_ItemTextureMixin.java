package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.core.SpriteRenderer;
import zombie.core.sprite.GenericSpriteRenderState;
import zombie.core.textures.TextureDraw;
import zombie.plz.PLZPerf;
import zombie.plz.PLZPerfStats;
import zombie.plz.access.PLZItemDrawerAccess;

@Mixin(targets = "zombie.core.skinnedmodel.model.WorldItemAtlas$ItemTexture")
abstract class WorldItemAtlas_ItemTextureMixin {
    @WrapOperation(
        method = "render(FFFFFFFFF)V",
        at = @At(
            value = "INVOKE",
            target = "Lzombie/core/SpriteRenderer;drawGeneric(Lzombie/core/textures/TextureDraw$GenericDrawer;)Lzombie/core/textures/TextureDraw;"
        )
    )
    private TextureDraw plz$joinPreviousItem(SpriteRenderer renderer, TextureDraw.GenericDrawer drawer, Operation<TextureDraw> original) {
        if (PLZPerf.ITEM_BATCHES) {
            GenericSpriteRenderState state = renderer.states.getPopulatingActiveState();
            if (state.numSprites > 0) {
                TextureDraw last = state.sprite[state.numSprites - 1];
                if (last.type == TextureDraw.Type.DrawModel && last.drawer instanceof PLZItemDrawerAccess batch) {
                    batch.plzAppend(drawer);
                    PLZPerfStats.item(true);
                    return last;
                }
            }
        }
        PLZPerfStats.item(false);
        return original.call(renderer, drawer);
    }
}
