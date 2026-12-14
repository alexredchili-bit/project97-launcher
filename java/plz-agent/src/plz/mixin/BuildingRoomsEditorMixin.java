package plz.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.buildingRooms.BuildingRoomsEditor;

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
}
