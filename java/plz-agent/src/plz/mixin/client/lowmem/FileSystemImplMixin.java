package plz.mixin.client.lowmem;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.HashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.fileSystem.FileSystemImpl;
import zombie.plz.PLZTexturePager;
import zombie.plz.access.PLZFileSystemImplAccess;
import zombie.plz.access.PLZTexturePackAccess;

@Mixin(FileSystemImpl.class)
abstract class FileSystemImplMixin implements PLZFileSystemImplAccess {
    @Shadow
    @Final
    private HashMap<String, ?> texturepackDevices;

    @Override
    public PLZTexturePackAccess plzPackDevice(String packName) {
        return (PLZTexturePackAccess) this.texturepackDevices.get(packName);
    }

    @Inject(method = "updateAsyncTransactions", at = @At("HEAD"))
    private void plz$tickTexturePager(CallbackInfo ci) {
        PLZTexturePager.tick();
    }

    @ModifyReturnValue(method = "hasWork", at = @At("RETURN"))
    private boolean plz$waitForPrefetchedPages(boolean busy) {
        return busy || PLZTexturePager.busy();
    }
}
