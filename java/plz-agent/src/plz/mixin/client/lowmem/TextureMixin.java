package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.core.opengl.RenderThread;
import zombie.core.textures.Mask;
import zombie.core.textures.Texture;
import zombie.core.textures.TextureID;
import zombie.plz.PLZTexturePager;
import zombie.plz.access.PLZTextureIDAccess;

@Mixin(Texture.class)
abstract class TextureMixin {
    @Shadow
    protected TextureID dataid;

    @Shadow
    protected Mask mask;

    @Shadow
    protected int width;

    @Shadow
    protected int height;

    @Shadow
    private int splitX;

    @Shadow
    private int splitY;

    @Unique
    private PLZTexturePager.Page plz$page() {
        return this.dataid == null ? null : ((PLZTextureIDAccess) (Object) this.dataid).plzPage();
    }

    @Inject(method = "getID", at = @At("HEAD"))
    private void plz$pageInOnGetId(CallbackInfoReturnable<Integer> cir) {
        PLZTexturePager.Page page = this.plz$page();
        if (page != null) {
            if (Thread.currentThread() == RenderThread.renderThread) {
                PLZTexturePager.ensure(page);
            } else {
                PLZTexturePager.pin(page);
            }
        }
    }

    @Inject(method = "getMask", at = @At("HEAD"), cancellable = true)
    private void plz$maskOnDemand(CallbackInfoReturnable<Mask> cir) {
        PLZTexturePager.Page page = this.mask == null ? this.plz$page() : null;
        if (page != null) {
            cir.setReturnValue(PLZTexturePager.mask(page, Math.max(0, this.splitX), Math.max(0, this.splitY), this.width, this.height));
        }
    }
}
