package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import zombie.iso.IsoGridSquare;
import zombie.iso.areas.IsoRoom;

@Mixin(IsoRoom.class)
abstract class IsoRoomMixin {
    // A room can span chunks that the main thread and a loader thread fill at the same time.
    @WrapMethod(method = "addSquare")
    private void plz$lockedAdd(IsoGridSquare square, Operation<Void> original) {
        synchronized (this) {
            original.call(square);
        }
    }

    @WrapMethod(method = "removeSquare")
    private void plz$lockedRemove(IsoGridSquare square, Operation<Void> original) {
        synchronized (this) {
            original.call(square);
        }
    }

    @WrapMethod(method = "clear")
    private void plz$lockedClear(boolean loading, Operation<Void> original) {
        synchronized (this) {
            original.call(loading);
        }
    }
}
