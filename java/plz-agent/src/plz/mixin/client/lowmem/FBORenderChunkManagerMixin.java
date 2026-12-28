package plz.mixin.client.lowmem;

import java.util.ArrayList;
import java.util.HashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.iso.fboRenderChunk.FBORenderChunk;
import zombie.iso.fboRenderChunk.FBORenderChunkManager;
import zombie.plz.PLZChunkTextures;

@Mixin(FBORenderChunkManager.class)
abstract class FBORenderChunkManagerMixin {
    @Shadow
    @Final
    HashMap<Integer, ArrayList<FBORenderChunk>> sizeChunkStore;

    @Inject(method = "recycle", at = @At("TAIL"))
    private void plz$trimPool(CallbackInfo ci) {
        PLZChunkTextures.afterRecycle(this.sizeChunkStore);
    }
}
