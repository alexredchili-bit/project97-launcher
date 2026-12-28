package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import zombie.buildingRooms.BREBuilding;
import zombie.iso.BuildingDef;
import zombie.plz.PLZRoomLists;

@Mixin(BREBuilding.class)
abstract class BREBuildingMixin {
    @WrapMethod(method = "applyChanges")
    private void plz$lockedApply(boolean loading, Operation<Void> original) {
        PLZRoomLists.WRITE.lock();
        try {
            original.call(loading);
        } finally {
            PLZRoomLists.WRITE.unlock();
        }
    }

    @WrapMethod(method = "removeFromWorld")
    private static void plz$lockedRemove(BuildingDef buildingDef, boolean loading, Operation<Void> original) {
        PLZRoomLists.WRITE.lock();
        try {
            original.call(buildingDef, loading);
        } finally {
            PLZRoomLists.WRITE.unlock();
        }
    }
}
