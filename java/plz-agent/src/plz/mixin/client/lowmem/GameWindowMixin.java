package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.GameWindow;
import zombie.core.PerformanceSettings;
import zombie.core.math.PZMath;
import zombie.plz.PLZFrameWait;
import zombie.plz.PLZHeapTarget;

@Mixin(GameWindow.class)
abstract class GameWindowMixin {
    @Shadow
    private static long currentTime;

    @Shadow
    private static long accumulator;

    @Inject(method = "mainThreadStart", at = @At("HEAD"))
    private static void plz$heapTarget(CallbackInfo ci) {
        PLZHeapTarget.start();
    }

    @Inject(method = "mainThreadStep", at = @At("RETURN"))
    private static void plz$planWait(CallbackInfo ci) {
        boolean uncapped = PerformanceSettings.instance.isFramerateUncapped();
        PLZFrameWait.next(uncapped ? 0L : currentTime + PZMath.secondsToNanos / PerformanceSettings.getLockFPS() - accumulator);
    }
}
