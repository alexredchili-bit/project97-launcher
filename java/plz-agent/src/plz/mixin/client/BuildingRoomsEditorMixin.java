package plz.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.function.Consumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import zombie.buildingRooms.BuildingRoomsEditor;
import zombie.iso.IsoGridSquare;
import zombie.plz.PLZFixes;
import zombie.plz.PLZPerf;
import zombie.plz.PLZRoomLists;

@Mixin(BuildingRoomsEditor.class)
abstract class BuildingRoomsEditorMixin {
    // Built once per cell, iterated backwards so the first occurrence wins exactly as indexOf does.
    @WrapOperation(
        method = "checkBuildingAndRoomIDs(Lzombie/iso/IsoMetaCell;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/ArrayList;indexOf(Ljava/lang/Object;)I")
    )
    private int plz$indexedRoom(
        ArrayList<Object> roomList, Object roomDef, Operation<Integer> original, @Share("plzRoomIndex") LocalRef<IdentityHashMap<Object, Integer>> index
    ) {
        if (!PLZPerf.LOADER_CPU_FIXES) {
            return original.call(roomList, roomDef);
        }

        IdentityHashMap<Object, Integer> map = index.get();
        if (map == null) {
            map = new IdentityHashMap<>(roomList.size() * 2);
            for (int r = roomList.size() - 1; r >= 0; r--) {
                map.put(roomList.get(r), r);
            }

            index.set(map);
        }

        return map.getOrDefault(roomDef, -1);
    }

    // Vanilla rebuilds every loaded square after each edit, about 0.4 s a time on a player's PC.
    @WrapOperation(
        method = "updateSquares",
        at = @At(value = "INVOKE", target = "Lzombie/buildingRooms/BuildingRoomsEditor;forEachSquare(Ljava/util/function/Consumer;)V", ordinal = 0)
    )
    private void plz$noteChangedSquares(
        BuildingRoomsEditor self, Consumer<IsoGridSquare> refresh, Operation<Void> original, @Share("plzChanged") LocalRef<ArrayList<IsoGridSquare>> changed
    ) {
        if (!PLZFixes.on(PLZFixes.ROOM_EDIT_SQUARES)) {
            original.call(self, refresh);
            return;
        }

        changed.set(new ArrayList<>());
        original.call(self, PLZRoomLists.noting(refresh, changed.get()));
    }

    @WrapOperation(
        method = "updateSquares",
        at = @At(value = "INVOKE", target = "Lzombie/buildingRooms/BuildingRoomsEditor;forEachSquare(Ljava/util/function/Consumer;)V", ordinal = 1)
    )
    private void plz$refreshChangedSquares(
        BuildingRoomsEditor self, Consumer<IsoGridSquare> refresh, Operation<Void> original, @Share("plzChanged") LocalRef<ArrayList<IsoGridSquare>> changed
    ) {
        if (changed.get() == null) {
            original.call(self, refresh);
            return;
        }

        PLZRoomLists.refreshChanged(changed.get(), refresh);
    }
}
