package zombie.plz;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import zombie.GameWindow;
import zombie.iso.BuildingDef;
import zombie.iso.IsoChunk;
import zombie.iso.IsoDirections;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMetaCell;
import zombie.iso.IsoMetaGrid;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.RoomDef;
import zombie.iso.areas.IsoBuilding;
import zombie.iso.areas.IsoRoom;
import zombie.iso.fboRenderChunk.FBORenderChunk;
import zombie.iso.objects.IsoLightSwitch;
import zombie.network.GameServer;
import zombie.plz.access.PLZIsoChunkRoomEditsAccess;

public final class PLZRoomLists {
    // Not fair: on a PC short of CPU a fair lock stalled single edits for up to 800 ms.
    private static final ReentrantReadWriteLock LOCK = new ReentrantReadWriteLock();

    // Leaf locks shared by the main and loader threads: never wait, call Lua or go from READ to WRITE while holding one.
    public static final Lock READ = LOCK.readLock();
    public static final Lock WRITE = LOCK.writeLock();

    private static final AtomicInteger edits = new AtomicInteger();
    private static final RoomDef EMPTIED = new RoomDef(-1L, "");

    private PLZRoomLists() {
    }

    // Only the game thread edits the tile lists, so its own tile lookups never need the lock.
    public static boolean onGameThread() {
        Thread thread = Thread.currentThread();
        return thread == GameServer.mainThread || thread == GameWindow.gameThread;
    }

    public static int edits() {
        return edits.get();
    }

    public static void edited() {
        edits.incrementAndGet();
    }

    public static IsoRoom known(IsoMetaCell cell, long roomID) {
        READ.lock();
        try {
            return cell.rooms.containsKey(roomID) ? cell.isoRooms.get(roomID) : null;
        } finally {
            READ.unlock();
        }
    }

    // An exception on a loader thread makes the game regenerate the whole chunk, so an emptied room must not cause one.
    public static RoomDef orEmptied(RoomDef def) {
        return def == null ? EMPTIED : def;
    }

    // Main thread only, before the chunk joins the world: no edit can land between this and the hand-over.
    public static void refresh(IsoChunk chunk) {
        if (((PLZIsoChunkRoomEditsAccess)(Object)chunk).plzRoomEditsAtLoad() == edits.get() || !PLZFixes.on(PLZFixes.ROOM_EDIT_REFRESH)) {
            return;
        }

        IsoMetaGrid grid = IsoWorld.instance.getMetaGrid();
        for (int z = chunk.getMinLevel(); z <= chunk.getMaxLevel(); z++) {
            for (IsoGridSquare square : chunk.getSquaresForLevel(z)) {
                if (square != null) {
                    refresh(grid, square);
                }
            }
        }
    }

    public static Consumer<IsoGridSquare> noting(Consumer<IsoGridSquare> refresh, List<IsoGridSquare> changed) {
        IsoMetaGrid grid = IsoWorld.instance.getMetaGrid();
        return square -> {
            long id = square.roomId;
            IsoRoom room = square.room;
            IsoBuilding roof = square.roofHideBuilding;
            BuildingDef beside = square.associatedBuilding;
            refresh.accept(square);
            // Room numbers count as a change: an edit renumbers other rooms, and chunk render data keeps the old ones.
            if (id != square.roomId || room != square.room || roof != square.roofHideBuilding
                || beside != grid.getAssociatedBuildingAt(square.x, square.y)) {
                changed.add(square);
            }
        };
    }

    public static void refreshChanged(List<IsoGridSquare> changed, Consumer<IsoGridSquare> refresh) {
        PLZFixes.hit(PLZFixes.ROOM_EDIT_SQUARES);
        for (int i = 0; i < changed.size(); i++) {
            IsoGridSquare square = changed.get(i);
            refresh.accept(square);
            // Walls and roofs over the border are drawn by the neighbour's chunk.
            for (int d = 0; d < 8; d++) {
                IsoGridSquare beside = square.getAdjacentSquare(IsoDirections.fromIndex(d));
                if (beside != null && beside.chunk != square.chunk) {
                    beside.invalidateRenderChunkLevel(FBORenderChunk.DIRTY_OBJECT_ADD | FBORenderChunk.DIRTY_CUTAWAYS);
                }
            }
        }
    }

    private static void refresh(IsoMetaGrid grid, IsoGridSquare square) {
        RoomDef outside = grid.getEmptyOutsideAt(square.x, square.y, square.z);
        IsoRoom outsideRoom = outside == null ? null : grid.getRoomByID(outside.id);
        square.roofHideBuilding = outsideRoom == null ? null : outsideRoom.building;
        square.associatedBuilding = grid.getAssociatedBuildingAt(square.x, square.y);

        RoomDef def = grid.getRoomAt(square.x, square.y, square.z);
        long id = def == null ? -1L : def.id;
        IsoRoom stale = square.roomId == -1L ? null : square.room;
        if (square.roomId == id && (stale == null ? null : stale.def) == def) {
            return;
        }

        PLZFixes.hit(PLZFixes.ROOM_EDIT_REFRESH);
        if (stale != null) {
            synchronized (stale) {
                stale.squares.remove(square);
            }
        }

        square.setRoomID(id);
        IsoRoom room = square.getRoom();
        if (room != null) {
            room.addSquare(square);
        }

        moveSwitches(square, stale, room);

        square.RecalcProperties();
    }

    // A switch registers with its room only while loading, and a room without switches never gets its lights.
    private static void moveSwitches(IsoGridSquare square, IsoRoom from, IsoRoom to) {
        for (int i = 0; i < square.getObjects().size(); i++) {
            IsoObject object = square.getObjects().get(i);
            if (object instanceof IsoLightSwitch lightSwitch && lightSwitch.lightRoom) {
                if (from != null) {
                    synchronized (from) {
                        from.lightSwitches.remove(lightSwitch);
                    }
                }

                if (to != null) {
                    synchronized (to) {
                        if (!to.lightSwitches.contains(lightSwitch)) {
                            to.lightSwitches.add(lightSwitch);
                        }
                    }
                }
            }
        }
    }
}
