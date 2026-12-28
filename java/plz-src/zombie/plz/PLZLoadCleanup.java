package zombie.plz;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import zombie.core.Core;
import zombie.debug.DebugLog;
import zombie.iso.sprite.IsoSprite;
import zombie.iso.sprite.IsoSpriteManager;
import zombie.network.GameClient;
import zombie.plz.access.PLZScriptTextAccess;

/** Runs once per world load, when every script and tile is read and before the first map chunk. */
public final class PLZLoadCleanup {
    private PLZLoadCleanup() {
    }

    public static void run(List<?> scriptCollections) {
        if (!PLZPerf.COMPACT_DATA || !GameClient.client) {
            return;
        }

        long start = System.nanoTime();
        // The debug script viewer shows this text; nothing else reads it once the scripts are parsed.
        if (!Core.debug) {
            for (Object collection : scriptCollections) {
                ((PLZScriptTextAccess) collection).plzDropText();
            }
        }

        int tiles = 0;
        for (IsoSprite sprite : IsoSpriteManager.instance.intMap.valueCollection()) {
            sprite.getProperties().compact();
            tiles++;
        }
        for (IsoSprite sprite : IsoSpriteManager.instance.namedMap.values()) {
            sprite.getProperties().compact();
        }
        DebugLog.log("PLZ: load cleanup, " + tiles + " tiles, " + (System.nanoTime() - start) / 1000000L + " ms");
    }

    /** Loading leaves hundreds of megabytes of dead model buffers that only a full collection frees. */
    public static void entered() {
        boolean collect = PLZPerf.COMPACT_DATA && collectsConcurrently();
        Thread t = new Thread(() -> {
            if (collect) {
                System.gc();
            }
            PLZTexturePager.dropUnusedCache();
        }, "plz-after-load");
        t.setDaemon(true);
        t.start();
    }

    private static boolean collectsConcurrently() {
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (gc.getName().startsWith("ZGC") || gc.getName().startsWith("Shenandoah")) {
                return true;
            }
        }
        return ManagementFactory.getRuntimeMXBean().getInputArguments().contains("-XX:+ExplicitGCInvokesConcurrent");
    }
}
