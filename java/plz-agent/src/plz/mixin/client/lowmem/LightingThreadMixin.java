package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.core.Core;
import zombie.iso.LightingThread;
import zombie.plz.PLZLightRest;

@Mixin(LightingThread.class)
abstract class LightingThreadMixin {
    @Shadow
    public boolean finished;

    @Inject(
        method = "runInner",
        at = @At(value = "INVOKE", target = "Lorg/lwjglx/opengl/Display;sync(I)V", shift = At.Shift.AFTER)
    )
    private void plz$restWhileNothingChanges(CallbackInfo ci) throws InterruptedException {
        while (!this.finished && PLZLightRest.resting(Core.dirtyGlobalLightsCount > 0)) {
            Thread.sleep(10L);
        }
    }
}
