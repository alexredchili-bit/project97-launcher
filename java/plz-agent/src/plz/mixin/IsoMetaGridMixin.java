package plz.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import zombie.iso.BuildingDef;
import zombie.iso.IsoMetaCell;
import zombie.iso.IsoMetaGrid;
import zombie.iso.RoomDef;
import zombie.iso.RoomID;
import zombie.iso.areas.IsoRoom;
import zombie.plz.PLZRoomLists;

@Mixin(IsoMetaGrid.class)
abstract class IsoMetaGridMixin {
    @Shadow
    public abstract IsoMetaCell getCellData(int x, int y);

    // Loader threads look rooms up while a room edit rewrites the same lists: a damaged list crashes every later edit.
    @WrapMethod(method = "getRoomByID")
    private IsoRoom plz$lockedRoomById(long roomID, Operation<IsoRoom> original) {
        IsoMetaCell cell = this.getCellData(RoomID.getCellX(roomID), RoomID.getCellY(roomID));
        IsoRoom known = cell == null ? null : PLZRoomLists.known(cell, roomID);
        if (known != null) {
            return known;
        }

        PLZRoomLists.WRITE.lock();
        try {
            return original.call(roomID);
        } finally {
            PLZRoomLists.WRITE.unlock();
        }
    }

    // A throw here makes the loader treat the saved chunk as corrupt and regenerate it.
    @WrapMethod(method = "getRoomAt")
    private RoomDef plz$lockedRoomAt(int x, int y, int z, Operation<RoomDef> original) {
        if (PLZRoomLists.onGameThread()) {
            return original.call(x, y, z);
        }

        PLZRoomLists.READ.lock();
        try {
            return original.call(x, y, z);
        } finally {
            PLZRoomLists.READ.unlock();
        }
    }

    @WrapMethod(method = "getEmptyOutsideAt")
    private RoomDef plz$lockedEmptyOutsideAt(int x, int y, int z, Operation<RoomDef> original) {
        if (PLZRoomLists.onGameThread()) {
            return original.call(x, y, z);
        }

        PLZRoomLists.READ.lock();
        try {
            return original.call(x, y, z);
        } finally {
            PLZRoomLists.READ.unlock();
        }
    }

    @WrapMethod(method = "getAssociatedBuildingAt(II)Lzombie/iso/BuildingDef;")
    private BuildingDef plz$lockedAssociatedBuildingAt(int x, int y, Operation<BuildingDef> original) {
        if (PLZRoomLists.onGameThread()) {
            return original.call(x, y);
        }

        PLZRoomLists.READ.lock();
        try {
            return original.call(x, y);
        } finally {
            PLZRoomLists.READ.unlock();
        }
    }
}
