package zombie.plz;

import com.sun.management.GarbageCollectionNotificationInfo;
import com.sun.management.HotSpotDiagnosticMXBean;
import com.sun.management.OperatingSystemMXBean;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import javax.management.Notification;
import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;

/** Keeps the Java heap near what this computer can spare, whatever limit the player picked. */
public final class PLZHeapTarget {
    private static final long STEP = 512L << 20;
    private static final long WINDOW_MS = 10_000L;
    private static final long HOLD_MS = 600_000L;
    private static HotSpotDiagnosticMXBean vm;
    private static long floor;
    private static long ceiling;
    private static long target;
    private static long windowStart;
    private static long busyMs;
    private static long raisedAt;

    private PLZHeapTarget() {
    }

    public static void start() {
        if (PLZPerf.HEAP_TARGET_MB == 0) {
            return;
        }
        try {
            ceiling = Runtime.getRuntime().maxMemory();
            long ram = ((OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getTotalMemorySize();
            floor = PLZPerf.HEAP_TARGET_MB > 0 ? (long) PLZPerf.HEAP_TARGET_MB << 20 : Math.max(3072L << 20, ram / 8L * 3L);
            if (floor >= ceiling) {
                return;
            }
            vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            windowStart = System.currentTimeMillis();
            set(floor);
            for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                if (!gc.getName().contains("Pauses") && gc instanceof NotificationEmitter emitter) {
                    emitter.addNotificationListener((n, o) -> collected(n), null, null);
                }
            }
        } catch (Exception | LinkageError e) {
            System.out.println("PLZ: heap target not set: " + e);
        }
    }

    // More room only when collecting takes over the clock, so garbage alone never raises the target.
    private static synchronized void collected(Notification n) {
        if (!GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(n.getType())) {
            return;
        }
        busyMs += GarbageCollectionNotificationInfo.from((CompositeData) n.getUserData()).getGcInfo().getDuration();
        long now = System.currentTimeMillis();
        long window = now - windowStart;
        if (window < WINDOW_MS) {
            return;
        }
        long next = next(target, busyMs * 100L / window, now - raisedAt);
        windowStart = now;
        busyMs = 0L;
        if (next > target) {
            raisedAt = now;
        }
        if (next != target) {
            set(next);
        }
    }

    static long next(long target, long busyPercent, long sinceRaisedMs) {
        if (busyPercent > 50L) {
            return Math.min(ceiling, target + STEP);
        }
        return busyPercent < 20L && sinceRaisedMs >= HOLD_MS ? Math.max(floor, target - STEP) : target;
    }

    private static void set(long bytes) {
        vm.setVMOption("SoftMaxHeapSize", Long.toString(bytes));
        target = bytes;
        System.out.println("PLZ: heap target " + (bytes >> 20) + " of " + (ceiling >> 20) + " MB");
    }
}
