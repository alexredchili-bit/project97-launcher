package plz.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.core.Core;

@Mixin(Core.class)
abstract class CoreMixin {
    @Shadow
    public abstract boolean allowOptionTextureCompression();

    // Uncompressed tile pages cost a P97 join ~17 GB of driver memory; the player's own options.ini value is left alone.
    @Inject(method = "getOptionTextureCompression", at = @At("HEAD"), cancellable = true)
    private void plz$forceTextureCompression(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(this.allowOptionTextureCompression());
    }
}
