package zombie.plz;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.stb.STBDXT;
import org.lwjgl.system.MemoryUtil;
import zombie.core.textures.ImageData;
import zombie.core.utils.BooleanGrid;
import zombie.debug.DebugType;

/** One compressed texture page, with its click mask, on disk or in native memory. */
final class PLZTextureBlob {
    private static final int MAGIC = 0x505A5458;
    private static final int VERSION = 1;
    private static final int FIXED_HEADER = 56;
    private static final int MAX_LEVELS = 16;
    private static final int DXT1 = 0x83F0;
    private static final int DXT5 = 0x83F3;

    final int internalFormat;
    final int levels;
    final int[] size;
    final int width;
    final int height;
    ByteBuffer data;

    private PLZTextureBlob(int internalFormat, int width, int height, int[] size, ByteBuffer data) {
        this.internalFormat = internalFormat;
        this.width = width;
        this.height = height;
        this.levels = size.length;
        this.size = size;
        this.data = data;
    }

    int bytes() {
        return this.data.capacity();
    }

    void free() {
        ByteBuffer d = this.data;
        this.data = null;
        if (d != null) {
            MemoryUtil.memFree(d);
        }
    }

    void upload() {
        int offset = 0;
        int w = this.width;
        int h = this.height;
        for (int level = 0; level < this.levels; level++) {
            ByteBuffer slice = this.data.duplicate();
            slice.position(offset).limit(offset + this.size[level]);
            GL13.glCompressedTexImage2D(GL11.GL_TEXTURE_2D, level, this.internalFormat, w, h, 0, slice.slice());
            offset += this.size[level];
            w = Math.max(1, w >> 1);
            h = Math.max(1, h >> 1);
        }
        if (this.levels > 1) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, 0x813D, this.levels - 1);
        }
    }

    static boolean compressorLoads() {
        long block = MemoryUtil.nmemCalloc(1L, 80L);
        try {
            STBDXT.nstb_compress_dxt_block(block + 64L, block, 1, STBDXT.STB_DXT_HIGHQUAL);
            return true;
        } catch (Throwable t) {
            DebugType.Mod.warn("PLZ: texture compressor not available, the graphics driver compresses instead: " + t);
            return false;
        } finally {
            MemoryUtil.nmemFree(block);
        }
    }

    /** Any thread. Fully opaque images take half the space of ones with transparency. */
    static PLZTextureBlob compress(ImageData image, int levels) {
        int width = image.getWidthHW();
        int height = image.getHeightHW();
        boolean opaque = image.getWidth() == width && image.getHeight() == height && opaque(level(image, 0, levels), width * height);
        int blockBytes = opaque ? 8 : 16;
        int[] size = new int[levels];
        int total = 0;
        for (int l = 0; l < levels; l++) {
            size[l] = blocks(Math.max(1, width >> l)) * blocks(Math.max(1, height >> l)) * blockBytes;
            total += size[l];
        }
        ByteBuffer data = MemoryUtil.memAlloc(total);
        long out = MemoryUtil.memAddress(data);
        long block = MemoryUtil.nmemAlloc(64L);
        for (int l = 0; l < levels; l++) {
            compressLevel(level(image, l, levels), Math.max(1, width >> l), Math.max(1, height >> l), opaque, block, out);
            out += size[l];
        }
        MemoryUtil.nmemFree(block);
        return new PLZTextureBlob(opaque ? DXT1 : DXT5, width, height, size, data);
    }

    // Without mipmaps the game uploads the pixels as they are; with them it multiplies alpha in first.
    private static long level(ImageData image, int level, int levels) {
        return MemoryUtil.memAddress0((levels > 1 ? image.getMipMapData(level) : image.getData()).getBuffer());
    }

    private static int blocks(int pixels) {
        return pixels + 3 >> 2;
    }

    private static boolean opaque(long pixels, int count) {
        for (int i = 0; i < count; i++) {
            if (MemoryUtil.memGetByte(pixels + 4L * i + 3L) != -1) {
                return false;
            }
        }
        return true;
    }

    private static void compressLevel(long pixels, int width, int height, boolean opaque, long block, long out) {
        for (int y = 0; y < height; y += 4) {
            for (int x = 0; x < width; x += 4) {
                int any = 0;
                for (int row = 0; row < 4; row++) {
                    long line = pixels + 4L * width * Math.min(y + row, height - 1);
                    for (int col = 0; col < 4; col++) {
                        int pixel = MemoryUtil.memGetInt(line + 4L * Math.min(x + col, width - 1));
                        any |= pixel;
                        MemoryUtil.memPutInt(block + 16L * row + 4L * col, pixel);
                    }
                }
                if (opaque) {
                    STBDXT.nstb_compress_dxt_block(out, block, 0, STBDXT.STB_DXT_HIGHQUAL);
                    out += 8L;
                } else {
                    if (any == 0) {
                        MemoryUtil.memPutLong(out, 0L);
                        MemoryUtil.memPutLong(out + 8L, 0L);
                    } else {
                        STBDXT.nstb_compress_dxt_block(out, block, 1, STBDXT.STB_DXT_HIGHQUAL);
                    }
                    out += 16L;
                }
            }
        }
    }

    /** Reads back the currently bound texture, or null when the driver stored it uncompressed. */
    static PLZTextureBlob readBack(int width, int height, int levels) {
        if (levels > MAX_LEVELS || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL13.GL_TEXTURE_COMPRESSED) == 0) {
            return null;
        }

        int format = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        int[] size = new int[levels];
        int total = 0;
        for (int level = 0; level < levels; level++) {
            size[level] = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, level, GL13.GL_TEXTURE_COMPRESSED_IMAGE_SIZE);
            if (size[level] <= 0) {
                return null;
            }
            total += size[level];
        }

        ByteBuffer data = MemoryUtil.memAlloc(total);
        int offset = 0;
        for (int level = 0; level < levels; level++) {
            ByteBuffer slice = data.duplicate();
            slice.position(offset).limit(offset + size[level]);
            GL13.glGetCompressedTexImage(GL11.GL_TEXTURE_2D, level, slice.slice());
            offset += size[level];
        }
        return new PLZTextureBlob(format, width, height, size, data);
    }

    void write(Path file, long key, BooleanGrid mask, int maskWidth, int maskHeight) throws IOException {
        int maskBytes = mask == null ? 0 : maskBytes(maskWidth, maskHeight);
        ByteBuffer head = ByteBuffer.allocate(FIXED_HEADER + 4 * MAX_LEVELS).order(ByteOrder.LITTLE_ENDIAN);
        head.putInt(MAGIC).putInt(VERSION).putLong(key).putInt(this.internalFormat).putInt(this.width).putInt(this.height).putInt(this.levels);
        head.putInt(this.data.capacity()).putInt(maskBytes).putInt(maskWidth).putInt(maskHeight).putLong(0L);
        for (int i = 0; i < MAX_LEVELS; i++) {
            head.putInt(i < this.levels ? this.size[i] : 0);
        }
        head.flip();

        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + "." + ProcessHandle.current().pid() + "-" + Thread.currentThread().threadId() + ".tmp");
        try {
            writeAll(tmp, head, mask, maskBytes);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void writeAll(Path tmp, ByteBuffer head, BooleanGrid mask, int maskBytes) throws IOException {
        try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            writeFully(out, head);
            writeFully(out, this.data.duplicate().clear());
            if (maskBytes > 0) {
                ByteBuffer m = ByteBuffer.allocate(maskBytes);
                mask.PutToByteBuffer(m);
                writeFully(out, m.clear());
            }
        }
    }

    static PLZTextureBlob read(Path file, long key) {
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer head = header(in, key);
            if (head == null) {
                return null;
            }
            int format = head.getInt(16);
            int width = head.getInt(20);
            int height = head.getInt(24);
            int levels = head.getInt(28);
            int dataBytes = head.getInt(32);
            if (levels < 1 || levels > MAX_LEVELS || dataBytes <= 0 || in.size() != FIXED_HEADER + 4L * MAX_LEVELS + dataBytes + head.getInt(36)) {
                return null;
            }
            int[] size = new int[levels];
            int total = 0;
            for (int i = 0; i < levels; i++) {
                size[i] = head.getInt(FIXED_HEADER + 4 * i);
                total += size[i];
            }
            if (total != dataBytes) {
                return null;
            }
            ByteBuffer data = MemoryUtil.memAlloc(dataBytes);
            if (!readFully(in, data)) {
                MemoryUtil.memFree(data);
                return null;
            }
            return new PLZTextureBlob(format, width, height, size, data.clear());
        } catch (IOException e) {
            return null;
        }
    }

    static boolean matches(Path file, long key) {
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            return header(in, key) != null;
        } catch (IOException e) {
            return false;
        }
    }

    static BooleanGrid readMask(Path file, long key) {
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer head = header(in, key);
            if (head == null || head.getInt(36) == 0) {
                return null;
            }
            in.position(FIXED_HEADER + 4L * MAX_LEVELS + head.getInt(32));
            ByteBuffer m = ByteBuffer.allocate(head.getInt(36));
            if (!readFully(in, m)) {
                return null;
            }
            BooleanGrid grid = new BooleanGrid(head.getInt(40), head.getInt(44));
            grid.LoadFromByteBuffer(m.clear());
            return grid;
        } catch (IOException e) {
            return null;
        }
    }

    private static ByteBuffer header(FileChannel in, long key) throws IOException {
        ByteBuffer head = ByteBuffer.allocate(FIXED_HEADER + 4 * MAX_LEVELS).order(ByteOrder.LITTLE_ENDIAN);
        if (!readFully(in, head)) {
            return null;
        }
        return head.getInt(0) == MAGIC && head.getInt(4) == VERSION && head.getLong(8) == key ? head : null;
    }

    private static int maskBytes(int width, int height) {
        return (width / 32 + (width % 32 != 0 ? 1 : 0)) * height * 4;
    }

    private static void writeFully(FileChannel out, ByteBuffer b) throws IOException {
        while (b.hasRemaining()) {
            out.write(b);
        }
    }

    private static boolean readFully(FileChannel in, ByteBuffer b) throws IOException {
        while (b.hasRemaining()) {
            if (in.read(b) < 0) {
                return false;
            }
        }
        return true;
    }
}
