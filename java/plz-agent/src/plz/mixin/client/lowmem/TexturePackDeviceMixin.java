package plz.mixin.client.lowmem;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.debug.DebugType;
import zombie.fileSystem.TexturePackDevice;
import zombie.plz.access.PLZTexturePackAccess;
import zombie.plz.access.PLZTexturePackPageAccess;

@Mixin(TexturePackDevice.class)
abstract class TexturePackDeviceMixin implements PLZTexturePackAccess {
    @Shadow
    String filename;

    @Shadow
    int version;

    @Shadow
    @Final
    HashMap<String, ?> pagemap;

    @Shadow
    @Final
    ArrayList<?> pages;

    @Shadow
    @Final
    HashMap<String, ?> submap;

    @Unique
    private long plz$pageSize;

    @Unique
    private long plz$stamp;

    @Shadow
    private void initMetaData() throws IOException {
        throw new AssertionError();
    }

    @Inject(method = "initMetaData", at = @At("HEAD"))
    private void plz$rememberFile(CallbackInfo ci) {
        if (this.pages.isEmpty()) {
            this.plz$stamp = this.plz$fileStamp();
        }
    }

    // A mod that updated between two joins has new page positions, but the game keeps the old index.
    @Inject(method = "createStream", at = @At("HEAD"))
    private void plz$readIndexAgain(CallbackInfoReturnable<InputStream> cir) throws IOException {
        synchronized (this.pages) {
            if (this.plz$stamp != 0L && this.plz$stamp != this.plz$fileStamp()) {
                DebugType.Mod.warn("PLZ: " + this.filename + " was updated while the game was running, restart the game to see its new tiles");
                this.pages.clear();
                this.pagemap.clear();
                this.submap.clear();
                this.initMetaData();
            }
        }
    }

    @Unique
    private long plz$fileStamp() {
        File file = new File(this.filename);
        return file.lastModified() * 31L + file.length();
    }

    // The PNG header sits right behind the page index, so peeking at it here costs no extra disk seek.
    @Inject(
        method = "readPage",
        at = @At(value = "FIELD", target = "Lzombie/fileSystem/TexturePackDevice$Page;pngStart:J", opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER)
    )
    private void plz$peekPageSize(TexturePackDevice.PositionInputStream input, CallbackInfoReturnable<Object> cir) throws IOException {
        int skip = this.version >= 1 ? 4 : 0;
        input.mark(skip + 24);
        byte[] head = input.readNBytes(skip + 24);
        input.reset();
        this.plz$pageSize = head.length == skip + 24 && head[skip + 1] == 'P' && head[skip + 2] == 'N' && head[skip + 3] == 'G'
            ? (long) plz$int(head, skip + 16) << 32 | plz$int(head, skip + 20) & 0xFFFFFFFFL
            : 0L;
    }

    @Inject(method = "readPage", at = @At("RETURN"))
    private void plz$keepPageSize(TexturePackDevice.PositionInputStream input, CallbackInfoReturnable<Object> cir) {
        ((PLZTexturePackPageAccess) cir.getReturnValue()).plzSetSize(this.plz$pageSize);
    }

    @Unique
    private static int plz$int(byte[] b, int at) {
        return (b[at] & 255) << 24 | (b[at + 1] & 255) << 16 | (b[at + 2] & 255) << 8 | b[at + 3] & 255;
    }

    @Override
    public String plzFileName() {
        return this.filename;
    }

    @Override
    public long plzPageSize(String pageName) {
        Object page = this.pagemap.get(pageName);
        return page == null ? 0L : ((PLZTexturePackPageAccess) page).plzSize();
    }
}
