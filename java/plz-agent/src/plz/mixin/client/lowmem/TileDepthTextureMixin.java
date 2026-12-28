package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.core.opengl.RenderThread;
import zombie.core.textures.Texture;
import zombie.plz.PLZPerf;
import zombie.plz.PLZTexturePager;
import zombie.tileDepth.TileDepthTexture;
import zombie.tileDepth.TilesetDepthTexture;

@Mixin(TileDepthTexture.class)
abstract class TileDepthTextureMixin {
    @Shadow
    @Final
    private TilesetDepthTexture tileset;

    @Shadow
    @Final
    private int width;

    @Shadow
    @Final
    private int height;

    @Shadow
    private float[] pixels;

    @Shadow
    @Final
    private String name;

    @Shadow
    private Texture texture;

    @Shadow
    private boolean empty;

    @Shadow
    private float clampPixelToUpperFloor(int x, int y, float pixel) {
        throw new AssertionError();
    }

    @Shadow
    private static void initClampedPixels() {
        throw new AssertionError();
    }

    @WrapOperation(method = "load", at = @At(value = "INVOKE", target = "Lzombie/tileDepth/TileDepthTexture;updateGPUTexture()V"))
    private void plz$packOnFileThread(TileDepthTexture self, Operation<Void> original) {
        if (PLZPerf.DEPTH_PAGING) {
            this.plz$store();
        } else {
            original.call(self);
        }
    }

    @Inject(method = "updateGPUTexture", at = @At("HEAD"), cancellable = true)
    private void plz$packOnRenderThread(CallbackInfo ci) {
        if (PLZPerf.DEPTH_PAGING) {
            if (this.texture == null) {
                this.texture = PLZTexturePager.depthTexture("DEPTH_" + this.name, this.width, this.height);
            }
            RenderThread.queueInvokeOnRenderContext(this::plz$store);
            ci.cancel();
        }
    }

    @Unique
    private void plz$store() {
        if (this.texture == null) {
            this.texture = PLZTexturePager.depthTexture("DEPTH_" + this.name, this.width, this.height);
        }

        synchronized (TileDepthTexture.class) {
            initClampedPixels();
        }

        byte[] out = new byte[this.width * this.height];
        boolean clamp = !this.tileset.getName().startsWith("roofs_");
        boolean any = false;
        float[] from = this.pixels;
        for (int y = 0; from != null && y < this.height; y++) {
            for (int x = 0; x < this.width; x++) {
                float pixel = from[x + y * this.width];
                if (pixel >= 0.0F) {
                    if (y < 64 && clamp) {
                        pixel = this.clampPixelToUpperFloor(x, y, pixel);
                    }
                    any = true;
                    out[x + y * this.width] = (byte) Math.max(1, (int) Math.floor(Math.min(pixel, 1.0F) * 255.0F) & 0xFF);
                }
            }
        }

        this.empty = !any;
        PLZTexturePager.setDepth(this.texture, out);
        if (!this.tileset.isKeepPixels()) {
            this.pixels = null;
        }
    }
}
