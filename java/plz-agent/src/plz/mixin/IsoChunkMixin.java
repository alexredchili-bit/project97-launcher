package plz.mixin;

import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import zombie.iso.IsoChunk;
import zombie.plz.PLZRoomLists;
import zombie.plz.access.PLZIsoChunkRoomEditsAccess;

@Mixin(IsoChunk.class)
abstract class IsoChunkMixin implements PLZIsoChunkRoomEditsAccess {
    @Unique
    private volatile int plz$roomEditsAtLoad;

    @Override
    public int plzRoomEditsAtLoad() {
        return this.plz$roomEditsAtLoad;
    }

    @Inject(method = "LoadChunk", at = @At("HEAD"))
    private void plz$noteRoomEdits(int wx, int wy, ByteBuffer fromServer, CallbackInfoReturnable<Boolean> cir) {
        this.plz$roomEditsAtLoad = PLZRoomLists.edits();
    }
}
