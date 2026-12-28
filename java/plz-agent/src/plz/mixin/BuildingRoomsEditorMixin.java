package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.buildingRooms.BuildingRoomsEditor;
import zombie.iso.IsoMetaCell;
import zombie.plz.PLZRoomLists;

@Mixin(BuildingRoomsEditor.class)
abstract class BuildingRoomsEditorMixin {
    @Unique
    private static final boolean plz$auditRoomIds = Boolean.getBoolean("plz.roomIdAudit");

    // Log-only audit, O(rooms^2) per map cell; RCSF runs it 4x per synced room record on every join.
    @Inject(method = "checkBuildingAndRoomIDs()V", at = @At("HEAD"), cancellable = true)
    private void plz$skipRoomIdAudit(CallbackInfo ci) {
        if (!plz$auditRoomIds) {
            ci.cancel();
        }
    }

    @WrapMethod(method = "recalculateBuildingAndRoomIDs(Lzombie/iso/IsoMetaCell;)V")
    private void plz$lockedRenumber(IsoMetaCell metaCell, Operation<Void> original) {
        PLZRoomLists.WRITE.lock();
        try {
            original.call(metaCell);
        } finally {
            PLZRoomLists.WRITE.unlock();
        }
    }

    // Once around the whole loop: a loader must not make the game thread queue again for every map cell.
    @WrapMethod(method = "recalculateBuildingAndRoomIDs()V")
    private void plz$lockedRenumberAll(Operation<Void> original) {
        PLZRoomLists.WRITE.lock();
        try {
            original.call();
        } finally {
            PLZRoomLists.WRITE.unlock();
        }
    }

    @WrapMethod(method = "applyChanges")
    private void plz$countEdit(boolean loading, Operation<Void> original) {
        try {
            original.call(loading);
        } finally {
            PLZRoomLists.edited();
        }
    }
}
