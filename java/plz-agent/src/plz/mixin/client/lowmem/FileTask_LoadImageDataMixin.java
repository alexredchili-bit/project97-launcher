package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.GameWindow;
import zombie.asset.FileTask_LoadImageData;
import zombie.core.textures.ImageData;
import zombie.plz.access.PLZLoadImageTaskAccess;
import zombie.plz.access.PLZTextureIDAccess;

@Mixin(FileTask_LoadImageData.class)
abstract class FileTask_LoadImageDataMixin implements PLZLoadImageTaskAccess {
    @Unique
    private PLZTextureIDAccess plz$tex;

    @Override
    public void plzLimitFor(PLZTextureIDAccess tex) {
        this.plz$tex = tex;
    }

    @Inject(method = "call", at = @At("RETURN"), cancellable = true)
    private void plz$limitWhileReading(CallbackInfoReturnable<Object> cir) {
        if (this.plz$tex != null && GameWindow.isIngameState() && cir.getReturnValue() instanceof ImageData image && image.getWidth() > 0) {
            cir.setReturnValue(this.plz$tex.plzLimit(image));
        }
    }
}
