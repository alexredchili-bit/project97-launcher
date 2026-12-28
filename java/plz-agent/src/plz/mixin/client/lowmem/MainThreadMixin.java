package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.MainThread;
import zombie.plz.PLZFrameWait;

@Mixin(MainThread.class)
abstract class MainThreadMixin {
    @WrapOperation(method = "mainLoop", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V"))
    private static void plz$sleepUntilFrame(Operation<Void> original) {
        PLZFrameWait.idle();
    }
}
