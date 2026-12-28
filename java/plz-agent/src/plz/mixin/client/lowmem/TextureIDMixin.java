package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.core.math.PZMath;
import zombie.core.opengl.RenderThread;
import zombie.core.textures.ImageData;
import zombie.core.textures.TextureID;
import zombie.plz.PLZTexturePager;
import zombie.plz.access.PLZTextureIDAccess;
import zombie.plz.access.PLZTextureIDParamsAccess;

@Mixin(TextureID.class)
abstract class TextureIDMixin implements PLZTextureIDAccess {
    @Shadow
    protected int width;

    @Shadow
    protected int widthHw;

    @Shadow
    protected int height;

    @Shadow
    protected int heightHw;

    @Shadow
    protected transient ImageData data;

    @Shadow
    protected transient int id;

    @Shadow
    private int glMagFilter;

    @Shadow
    private int glMinFilter;

    @Shadow
    protected int flags;

    @Shadow
    private int internalFormat;

    @Shadow
    public TextureID.TextureIDAssetParams assetParams;

    @Unique
    private PLZTexturePager.Page plz$page;

    @Unique
    private PLZTexturePager.Page plz$takeOver;

    @Shadow
    private ImageData limitMaxSize(ImageData data) {
        throw new AssertionError();
    }

    @Shadow
    private void generateHwId(boolean setPixels) {
        throw new AssertionError();
    }

    @Inject(method = {"bind", "bindalways"}, at = @At("HEAD"))
    private void plz$pageInOnBind(CallbackInfoReturnable<Boolean> cir) {
        if (this.plz$page != null) {
            PLZTexturePager.ensure(this.plz$page);
        }
    }

    @Inject(method = "getID", at = @At("HEAD"))
    private void plz$pageInOnGetId(CallbackInfoReturnable<Integer> cir) {
        if (this.plz$page != null) {
            if (Thread.currentThread() == RenderThread.renderThread) {
                PLZTexturePager.ensure(this.plz$page);
            } else {
                PLZTexturePager.pin(this.plz$page);
            }
        }
    }

    @Inject(method = "createTexture(Z)V", at = @At("HEAD"), cancellable = true)
    private void plz$pagesMakeTheirOwn(boolean setPixels, CallbackInfo ci) {
        if (this.plz$page != null) {
            ci.cancel();
        }
    }

    @Inject(method = "createTexture()V", at = @At("TAIL"))
    private void plz$takeOverLooseImage(CallbackInfo ci) {
        PLZTexturePager.Page page = this.plz$takeOver;
        this.plz$takeOver = null;
        if (page != null && this.plz$page == null && this.id != -1
            && PLZTexturePager.takeOver(page, this.width, this.height, this.widthHw, this.heightHw)) {
            this.plz$page = page;
        }
    }

    @Inject(method = {"destroy", "setImageData"}, at = @At("HEAD"))
    private void plz$dropPage(CallbackInfo ci) {
        if (this.plz$page != null) {
            PLZTexturePager.forget(this.plz$page);
            this.plz$page = null;
        }
    }

    @Inject(method = "isDestroyed", at = @At("HEAD"), cancellable = true)
    private void plz$pagedOutIsNotDestroyed(CallbackInfoReturnable<Boolean> cir) {
        if (this.plz$page != null) {
            cir.setReturnValue(false);
        }
    }

    @Override
    public PLZTexturePager.Page plzPage() {
        return this.plz$page;
    }

    @Override
    public void plzAdopt(PLZTexturePager.Page page, int width, int height) {
        this.width = width;
        this.height = height;
        this.widthHw = PZMath.smallestEncompassingPowerOfTwo(width);
        this.heightHw = PZMath.smallestEncompassingPowerOfTwo(height);
        this.glMagFilter = (this.flags & 2) != 0 ? 9728 : 9729;
        this.glMinFilter = (this.flags & 64) != 0 ? 9987 : (this.flags & 1) != 0 ? 9728 : 9729;
        this.plz$page = page;
    }

    @Override
    public void plzTakeOverLater(PLZTexturePager.Page page) {
        this.plz$takeOver = page;
    }

    @Override
    public ImageData plzLimit(ImageData image, int flags) {
        this.plz$setFlags(flags);
        return this.limitMaxSize(image);
    }

    @Override
    public ImageData plzLimit(ImageData image) {
        return this.limitMaxSize(image);
    }

    @Unique
    private void plz$setFlags(int flags) {
        this.assetParams = new TextureID.TextureIDAssetParams();
        ((PLZTextureIDParamsAccess) (Object) this.assetParams).plzSetFlags(flags);
    }

    @Override
    public void plzUploadImage(ImageData image, int flags) {
        this.plz$setFlags(flags);
        this.data = image;
        this.internalFormat = 6408;
        this.generateHwId(true);
    }

    @Override
    public void plzSetUploaded(int glId, int internalFormat) {
        this.id = glId;
        this.internalFormat = internalFormat;
    }

    @Override
    public int plzGlId() {
        return this.id;
    }

    @Override
    public int plzMinFilter() {
        return this.glMinFilter;
    }

    @Override
    public int plzMagFilter() {
        return this.glMagFilter;
    }

    @Override
    public void plzClearGlId() {
        this.id = -1;
    }
}
