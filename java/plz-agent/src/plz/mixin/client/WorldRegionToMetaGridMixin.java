package plz.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import zombie.iso.BuildingDef;
import zombie.iso.areas.isoregion.metagrid.WorldRegionToMetaGrid;
import zombie.plz.PLZRoomLists;

@Mixin(WorldRegionToMetaGrid.class)
abstract class WorldRegionToMetaGridMixin {
    @WrapMethod(method = "addToMetaGrid")
    private void plz$lockedAdd(BuildingDef buildingDef, Operation<Void> original) {
        PLZRoomLists.WRITE.lock();
        try {
            original.call(buildingDef);
        } finally {
            PLZRoomLists.edited();
            PLZRoomLists.WRITE.unlock();
        }
    }

    @WrapMethod(method = "removeFromMetaGrid")
    private void plz$lockedRemove(BuildingDef buildingDef, Operation<Void> original) {
        PLZRoomLists.WRITE.lock();
        try {
            original.call(buildingDef);
        } finally {
            PLZRoomLists.edited();
            PLZRoomLists.WRITE.unlock();
        }
    }

    // Empties the pooled rooms a loader thread may still be testing a tile against.
    @WrapMethod(method = "discardBuilding")
    private void plz$lockedDiscard(BuildingDef buildingDef, boolean releaseRooms, Operation<Void> original) {
        PLZRoomLists.WRITE.lock();
        try {
            original.call(buildingDef, releaseRooms);
        } finally {
            PLZRoomLists.WRITE.unlock();
        }
    }
}
