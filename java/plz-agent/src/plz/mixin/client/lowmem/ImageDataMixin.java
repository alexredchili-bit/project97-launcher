package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.core.textures.ImageData;
import zombie.core.textures.MipMapLevel;
import zombie.debug.DebugOptions;
import zombie.plz.PLZMipMaps;
import zombie.plz.PLZPerf;

@Mixin(ImageData.class)
abstract class ImageDataMixin {
    @Shadow
    public boolean preserveTransparentColor;

    @Inject(method = "scaleMipLevelMaxAlpha", at = @At("HEAD"), cancellable = true)
    private void plz$scaleVisible(MipMapLevel parentLevel, MipMapLevel subLevel, int levelNo, CallbackInfo ci) {
        if (PLZPerf.FAST_MIPMAPS && !DebugOptions.instance.isoSprite.worldMipmapColors.getValue()) {
            PLZMipMaps.scaleVisible(parentLevel, subLevel, this.preserveTransparentColor);
            ci.cancel();
        }
    }

    @Inject(method = "scaleMipLevelAverage", at = @At("HEAD"), cancellable = true)
    private void plz$scaleAverage(MipMapLevel parentLevel, MipMapLevel subLevel, int levelNo, CallbackInfo ci) {
        if (PLZPerf.FAST_MIPMAPS && !DebugOptions.instance.isoSprite.worldMipmapColors.getValue()) {
            PLZMipMaps.scaleAverage(parentLevel, subLevel);
            ci.cancel();
        }
    }

    @Inject(method = "performPreMultipliedAlpha(Lzombie/core/textures/MipMapLevel;)V", at = @At("HEAD"), cancellable = true)
    private void plz$multiplyAlpha(MipMapLevel level, CallbackInfo ci) {
        if (PLZPerf.FAST_MIPMAPS) {
            PLZMipMaps.multiplyAlpha(level);
            ci.cancel();
        }
    }
}
