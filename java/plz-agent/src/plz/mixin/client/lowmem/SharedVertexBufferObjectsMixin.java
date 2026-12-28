package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.core.opengl.SharedVertexBufferObjects;
import zombie.plz.PLZPerf;
import zombie.plz.PLZPersistentVbo;

@Mixin(SharedVertexBufferObjects.class)
abstract class SharedVertexBufferObjectsMixin {
    @Shadow
    private int sequence;

    // Starting over at buffer 0 makes a persistent mapping wait until the graphics card is done with the last frame.
    @Inject(method = "startFrame", at = @At("HEAD"), cancellable = true)
    private void plz$keepGoingRound(CallbackInfo ci) {
        if (PLZPerf.WATER_RING && this.sequence >= 0 && PLZPersistentVbo.usePersistent()) {
            ci.cancel();
        }
    }
}
