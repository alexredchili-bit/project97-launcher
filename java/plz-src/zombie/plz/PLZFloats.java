package zombie.plz;

import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Lossless deflate for float arrays: equal byte positions stored together, which compresses twice as well. */
final class PLZFloats {
    private static final ThreadLocal<Inflater> INFLATER = ThreadLocal.withInitial(() -> new Inflater(true));

    private PLZFloats() {
    }

    static byte[] deflate(float[] in, int n) {
        byte[] planes = new byte[4 * n];
        for (int i = 0; i < n; i++) {
            int bits = Float.floatToRawIntBits(in[i]);
            planes[i] = (byte) (bits >>> 24);
            planes[n + i] = (byte) (bits >>> 16);
            planes[2 * n + i] = (byte) (bits >>> 8);
            planes[3 * n + i] = (byte) bits;
        }
        Deflater deflater = new Deflater(Deflater.BEST_SPEED, true);
        try {
            deflater.setInput(planes);
            deflater.finish();
            byte[] out = new byte[planes.length / 2 + 64];
            int size = 0;
            while (!deflater.finished()) {
                if (size == out.length) {
                    out = Arrays.copyOf(out, size + planes.length / 4 + 64);
                }
                size += deflater.deflate(out, size, out.length - size);
            }
            return Arrays.copyOf(out, size);
        } finally {
            deflater.end();
        }
    }

    static float[] inflate(byte[] in, int n) {
        byte[] planes = new byte[4 * n];
        Inflater inflater = INFLATER.get();
        inflater.reset();
        inflater.setInput(in);
        try {
            int size = 0;
            while (size < planes.length) {
                int got = inflater.inflate(planes, size, planes.length - size);
                if (got == 0) {
                    throw new IllegalStateException("animation data ends early");
                }
                size += got;
            }
        } catch (DataFormatException e) {
            throw new IllegalStateException(e);
        }
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            out[i] = Float.intBitsToFloat(
                (planes[i] & 255) << 24 | (planes[n + i] & 255) << 16 | (planes[2 * n + i] & 255) << 8 | planes[3 * n + i] & 255
            );
        }
        return out;
    }
}
