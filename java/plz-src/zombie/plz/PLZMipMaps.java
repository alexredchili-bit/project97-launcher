package zombie.plz;

import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;
import zombie.core.textures.MipMapLevel;

/** Byte for byte what ImageData computes, on whole pixels instead of single buffer reads. */
public final class PLZMipMaps {
    private static final int EVEN = 0x00FF00FF;

    private PLZMipMaps() {
    }

    /** Averages only the pixels that show, so edges keep their opacity. */
    public static void scaleVisible(MipMapLevel parent, MipMapLevel sub, boolean keepTransparent) {
        int width = parent.width;
        int height = parent.height;
        long out = address(sub);
        for (int y = 0; y < sub.height; y++) {
            long line = address(parent) + 8L * y * width;
            long below = y * 2 + 1 < height ? line + 4L * width : 0L;
            for (int x = 0; x < sub.width; x++, out += 4L) {
                long at = 8L * x;
                boolean right = x * 2 + 1 < width;
                int a = MemoryUtil.memGetInt(line + at);
                int b = right ? MemoryUtil.memGetInt(line + at + 4L) : 0;
                int c = below != 0L ? MemoryUtil.memGetInt(below + at) : 0;
                int d = right && below != 0L ? MemoryUtil.memGetInt(below + at + 4L) : 0;
                int n = 0;
                int even = 0;
                int odd = 0;
                if (keepTransparent || a >>> 24 != 0) {
                    n = 1;
                    even = a & EVEN;
                    odd = a >>> 8 & EVEN;
                }
                if (b >>> 24 != 0) {
                    n++;
                    even += b & EVEN;
                    odd += b >>> 8 & EVEN;
                }
                if (c >>> 24 != 0) {
                    n++;
                    even += c & EVEN;
                    odd += c >>> 8 & EVEN;
                }
                if (d >>> 24 != 0) {
                    n++;
                    even += d & EVEN;
                    odd += d >>> 8 & EVEN;
                }
                MemoryUtil.memPutInt(out, average(even, odd, n));
            }
        }
        sub.rewind();
    }

    public static void scaleAverage(MipMapLevel parent, MipMapLevel sub) {
        int width = parent.width;
        int height = parent.height;
        long out = address(sub);
        for (int y = 0; y < sub.height; y++) {
            long line = address(parent) + 8L * y * width;
            long below = y * 2 + 1 < height ? line + 4L * width : 0L;
            for (int x = 0; x < sub.width; x++, out += 4L) {
                long at = 8L * x;
                boolean right = x * 2 + 1 < width;
                int p = MemoryUtil.memGetInt(line + at);
                int n = 1;
                int even = p & EVEN;
                int odd = p >>> 8 & EVEN;
                if (right) {
                    p = MemoryUtil.memGetInt(line + at + 4L);
                    n++;
                    even += p & EVEN;
                    odd += p >>> 8 & EVEN;
                }
                if (below != 0L) {
                    p = MemoryUtil.memGetInt(below + at);
                    n++;
                    even += p & EVEN;
                    odd += p >>> 8 & EVEN;
                    if (right) {
                        p = MemoryUtil.memGetInt(below + at + 4L);
                        n++;
                        even += p & EVEN;
                        odd += p >>> 8 & EVEN;
                    }
                }
                MemoryUtil.memPutInt(out, average(even, odd, n));
            }
        }
        sub.rewind();
    }

    private static int average(int even, int odd, int n) {
        return switch (n) {
            case 0 -> 0;
            case 1 -> even | odd << 8;
            case 2 -> even >>> 1 & EVEN | (odd >>> 1 & EVEN) << 8;
            case 3 -> (even & 0xFFFF) / 3 | (even >>> 16) / 3 << 16 | (odd & 0xFFFF) / 3 << 8 | (odd >>> 16) / 3 << 24;
            default -> even >>> 2 & EVEN | (odd >>> 2 & EVEN) << 8;
        };
    }

    public static void multiplyAlpha(MipMapLevel level) {
        long at = address(level);
        long end = at + 4L * level.width * level.height;
        for (; at < end; at += 4L) {
            int p = MemoryUtil.memGetInt(at);
            int alpha = p >>> 24;
            if (alpha == 0) {
                if (p != 0) {
                    MemoryUtil.memPutInt(at, 0);
                }
            } else if (alpha != 255) {
                int r = (p & 0xFF) * alpha / 255;
                int g = (p >>> 8 & 0xFF) * alpha / 255;
                int b = (p >>> 16 & 0xFF) * alpha / 255;
                MemoryUtil.memPutInt(at, r | g << 8 | b << 16 | alpha << 24);
            }
        }
    }

    private static long address(MipMapLevel level) {
        ByteBuffer buffer = level.getBuffer();
        if (buffer.capacity() < level.getDataSize()) {
            throw new IndexOutOfBoundsException(buffer.capacity() + " bytes for " + level.width + "x" + level.height);
        }
        return MemoryUtil.memAddress0(buffer);
    }
}
