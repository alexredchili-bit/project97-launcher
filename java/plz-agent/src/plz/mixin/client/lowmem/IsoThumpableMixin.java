package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.iso.IsoLightSource;
import zombie.iso.objects.IsoThumpable;
import zombie.plz.PLZPerf;

@Mixin(IsoThumpable.class)
abstract class IsoThumpableMixin {
    @Shadow
    private IsoLightSource lightSource;

    @Shadow
    private String lightSourceFuel;

    @Shadow
    public abstract float getLifeLeft();

    // update() only ever touches the light and its fuel, but searches the whole tile first.
    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void plz$nothingToUpdate(CallbackInfo ci) {
        if (PLZPerf.IDLE_OBJECT_SKIP && this.lightSource == null && this.lightSourceFuel == null && !(this.getLifeLeft() > -1.0F)) {
            ci.cancel();
        }
    }
}
