package zombie.plz;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Slows the lighting thread down while nothing it draws from has changed, and finds removed lamps in one pass. */
public final class PLZLightRest {
    private static final long SETTLE_NANOS = 1_500_000_000L;
    private static final long LAMP_SETTLE_NANOS = 500_000_000L;
    private static final long REST_NANOS = 300_000_000L;

    private static final Set<Object> LAMPS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final float[] PLAYER = new float[8];

    private static boolean lampsKnown;
    private static int torches;
    private static int lastTorches;
    private static volatile long restAfter = System.nanoTime();
    private static long ranAt;

    private PLZLightRest() {
    }

    public static void beginLights() {
        lampsKnown = false;
        torches = 0;
    }

    public static void endLights() {
        if (torches != lastTorches) {
            lastTorches = torches;
            changed();
        }
    }

    public static boolean hasLamp(Collection<?> lamps, Object lamp) {
        if (!lampsKnown) {
            LAMPS.clear();
            LAMPS.addAll(lamps);
            lampsKnown = true;
        }
        return LAMPS.contains(lamp);
    }

    public static void torch(float... values) {
        for (float v : values) {
            torches = torches * 31 + Math.round(v * 50.0F);
        }
    }

    public static void player(float... values) {
        boolean moved = false;
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - PLAYER[i]) > 0.01F) {
                PLAYER[i] = values[i];
                moved = true;
            }
        }
        if (moved) {
            changed();
        }
    }

    public static void changed() {
        settle(SETTLE_NANOS);
    }

    /** Televisions and fires flicker every few seconds, so a lamp keeps the thread busy for a shorter time. */
    public static void lampChanged() {
        settle(LAMP_SETTLE_NANOS);
    }

    private static void settle(long nanos) {
        long until = System.nanoTime() + nanos;
        if (until - restAfter > 0L) {
            restAfter = until;
        }
    }

    /** True while the lighting thread should hold off its next update. */
    public static boolean resting(boolean dirty) {
        long now = System.nanoTime();
        if (PLZPerf.LIGHT_REST && !dirty && now - restAfter > 0L && now - ranAt < REST_NANOS) {
            return true;
        }
        ranAt = now;
        return false;
    }
}
