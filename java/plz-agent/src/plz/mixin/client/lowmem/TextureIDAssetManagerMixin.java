package plz.mixin.client.lowmem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.asset.Asset;
import zombie.asset.AssetManager;
import zombie.core.textures.TextureID;
import zombie.core.textures.TextureIDAssetManager;
import zombie.fileSystem.FileTask;
import zombie.plz.PLZPerf;
import zombie.plz.PLZTexturePager;
import zombie.plz.access.PLZLoadImageTaskAccess;
import zombie.plz.access.PLZTextureIDAccess;
import zombie.plz.access.PLZTextureIDParamsAccess;

@Mixin(TextureIDAssetManager.class)
abstract class TextureIDAssetManagerMixin extends AssetManager {
    @Inject(method = "startLoading", at = @At("HEAD"), cancellable = true)
    private void plz$adoptPackPage(Asset asset, CallbackInfo ci) {
        TextureID.TextureIDAssetParams params = ((TextureID) asset).assetParams;
        if (params == null) {
            return;
        }

        PLZTextureIDParamsAccess access = (PLZTextureIDParamsAccess) (Object) params;
        PLZTextureIDAccess tex = (PLZTextureIDAccess) (Object) asset;
        boolean ready;
        if (access.plzPackName() != null) {
            ready = PLZTexturePager.adopt(tex, access.plzPackName(), access.plzPageName(), access.plzFlags());
        } else {
            int flags = PLZTexturePager.looseFlags(access.plzFlags());
            int adopted = PLZTexturePager.adoptLoose(tex, asset.getPath().getPath(), flags);
            access.plzSetFlags(adopted == 2 ? PLZTexturePager.rawFlags(flags) : flags);
            ready = adopted == 1;
        }
        if (ready) {
            this.onLoadingSucceeded(asset);
            ci.cancel();
        }
    }

    @ModifyArg(
        method = "startLoading",
        at = @At(value = "INVOKE", target = "Lzombie/asset/AssetTask_RunFileTask;<init>(Lzombie/fileSystem/FileTask;Lzombie/asset/Asset;)V")
    )
    private FileTask plz$limitWhileReading(FileTask task, Asset asset) {
        if (PLZPerf.FAST_MIPMAPS && task instanceof PLZLoadImageTaskAccess access) {
            access.plzLimitFor((PLZTextureIDAccess) (Object) asset);
        }
        return task;
    }
}
