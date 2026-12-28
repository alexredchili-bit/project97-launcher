package zombie.plz;

/** Sleeps the game thread until shortly before its next frame; vanilla spins on a whole core instead. */
public final class PLZFrameWait {
    private static final long SPIN_NANOS = 2_500_000L;
    private static long dueAt;

    private PLZFrameWait() {
    }

    public static void next(long nanoTime) {
        dueAt = nanoTime;
    }

    public static void idle() {
        if (PLZPerf.FRAME_SLEEP && dueAt != 0L && dueAt - System.nanoTime() > SPIN_NANOS) {
            try {
                Thread.sleep(1L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        } else {
            Thread.yield();
        }
    }
}
