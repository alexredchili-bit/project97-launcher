package zombie.plz;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import zombie.characters.IsoPlayer;
import zombie.core.opengl.RenderThread;
import zombie.debug.DebugType;
import zombie.gameStates.IngameState;
import zombie.iso.IsoWorld;

/** Frame times and heap use, logged every ten seconds while measuring. */
public final class PLZPerfStats {
    private static final long EVERY_NANOS = 10_000_000_000L;
    private static final int[] frames = new int[4096];
    private static int count;
    private static long last;
    private static long windowStart;
    private static final long[] cpuBefore = new long[3];
    private static int items;
    private static int itemDraws;

    private PLZPerfStats() {
    }

    public static void item(boolean joined) {
        items++;
        itemDraws += joined ? 0 : 1;
    }

    // Percent of one core since the last line: game thread, drawing thread, whole game.
    private static String cpu(double seconds) {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        long[] now = {
            threads.getCurrentThreadCpuTime(),
            RenderThread.renderThread == null ? 0L : threads.getThreadCpuTime(RenderThread.renderThread.threadId()),
            ((OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getProcessCpuTime(),
        };
        StringBuilder text = new StringBuilder(" cpuPct=");
        for (int i = 0; i < now.length; i++) {
            text.append(i == 0 ? "" : "/").append(Math.round((now[i] - cpuBefore[i]) / seconds / 1.0e7));
            cpuBefore[i] = now[i];
        }
        return text.toString();
    }

    static void frame() {
        long t = System.nanoTime();
        if (last != 0L && count < frames.length) {
            frames[count++] = (int) Math.min(Integer.MAX_VALUE, (t - last) / 1000L);
        }
        last = t;
        if (windowStart == 0L) {
            windowStart = t;
        }
        if (t - windowStart < EVERY_NANOS || count == 0) {
            return;
        }

        int n = count;
        double seconds = (t - windowStart) / 1.0e9;
        Arrays.sort(frames, 0, n);
        int slow = 0;
        for (int i = n - 1; i >= 0 && frames[i] > 50000; i--) {
            slow++;
        }
        Runtime rt = Runtime.getRuntime();
        IsoPlayer p = IsoPlayer.getInstance();
        boolean playing = IngameState.instance != null && IsoWorld.instance.currentCell != null && p != null;
        DebugType.Mod.println(
            "PLZ stats: fps=" + Math.round(n / seconds) + " p50ms=" + ms(n / 2) + " p99ms=" + ms(n * 99 / 100) + " maxMs=" + ms(n - 1)
                + " over50ms=" + slow + cpu(seconds) + " items=" + items / n + "/" + itemDraws / n + " heapUsedMB=" + (rt.totalMemory() - rt.freeMemory() >> 20) + " heapMB=" + (rt.totalMemory() >> 20)
                + (playing ? " at=" + (int) p.getX() + "," + (int) p.getY() + " objects=" + IsoWorld.instance.currentCell.getObjectList().size() : "")
                + " | " + PLZTexturePager.describe() + " | " + PLZPackedClip.describe() + (playing ? " | " + PLZChunkTextures.describe() : "")
        );
        items = 0;
        itemDraws = 0;
        count = 0;
        windowStart = System.nanoTime();
        last = windowStart;
    }

    private static float ms(int i) {
        return frames[i] / 100 / 10.0F;
    }
}
