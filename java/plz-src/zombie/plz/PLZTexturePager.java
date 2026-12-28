package zombie.plz;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;
import zombie.GameWindow;
import zombie.ZomboidFileSystem;
import zombie.core.Core;
import zombie.core.SpriteRenderer;
import zombie.core.math.PZMath;
import zombie.core.opengl.RenderThread;
import zombie.core.textures.ImageData;
import zombie.core.textures.Mask;
import zombie.core.textures.Texture;
import zombie.core.utils.BooleanGrid;
import zombie.debug.DebugType;
import zombie.iso.IsoChunk;
import zombie.iso.IsoChunkMap;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.sprite.IsoSprite;
import zombie.iso.sprite.IsoSpriteInstance;
import zombie.iso.fboRenderChunk.FBORenderChunk;
import zombie.plz.access.PLZFileSystemImplAccess;
import zombie.plz.access.PLZTextureIDAccess;
import zombie.plz.access.PLZTexturePackAccess;

/** Texture pack pages load on first use and leave video memory again when the budget is full. */
public final class PLZTexturePager {
    private static final int ABSENT = 0;
    private static final int QUEUED = 1;
    private static final int DECODING = 2;
    private static final int DECODED = 3;
    private static final int RESIDENT = 4;
    private static final int FAILED = 5;

    private static final int FLAG_COMPRESS = 4;
    private static final int FLAG_NO_PIXELS = 16;
    private static final int FLAG_MIPMAPS = 64;
    private static final int FLAG_MAX_SIZE = 384;
    private static final Set<String> BOOT_PACKS = Set.of("UI", "UI2", "IconsMoveables", "RadioIcons", "ApComUI", "Mechanics", "WeatherFx");
    private static final String LOOSE = "loose";
    private static final String SUFFIX = ".ptx";
    private static final int SMALL = 256;
    private static final int PNG_IDAT = 0x49444154;
    private static final int PNG_ACTL = 0x6163544C;
    private static final long BUDGET = (long) PLZPerf.TEXTURE_BUDGET_MB << 20;
    private static final long MIN_IDLE_MS = 15000L;
    private static final long DECODED_LIMIT = 48L << 20;
    private static final long UPLOAD_NANOS = 3_000_000L;
    private static final long UPLOAD_NANOS_SLOW = 30_000_000L;

    private static final ConcurrentHashMap<String, Page> pages = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<Page> uploads = new ConcurrentLinkedQueue<>();
    private static final AtomicInteger inFlight = new AtomicInteger();
    private static final AtomicLong decodedBytes = new AtomicLong();
    private static final AtomicInteger threadIndex = new AtomicInteger();
    private static final ArrayList<Page> resident = new ArrayList<>();
    private static volatile ThreadPoolExecutor workers;
    private static volatile ThreadPoolExecutor compressors;
    private static volatile boolean canCompress;
    private static volatile long now = System.currentTimeMillis();
    private static long lastTick;
    private static volatile long frameNanos;
    private static volatile boolean tickQueued;
    private static volatile boolean redraw;
    private static volatile Path cacheRoot;
    private static final long MIN_FREE_DISK = 3L << 30;
    private static final long MAX_CACHE = 4L << 30;
    private static final long RETRY_MS = 2000L;
    private static int diskChecks;
    private static boolean diskHasRoom = true;
    private static volatile long glKey;
    private static long residentBytes;
    private static long nextEvict;

    private static int statSync;
    private static int statAsync;
    private static int statCacheHit;
    private static int statEvicted;
    private static final AtomicInteger statCompressed = new AtomicInteger();
    private static int statDepth;
    private static final AtomicInteger loosePages = new AtomicInteger();
    private static final AtomicInteger depthPages = new AtomicInteger();
    private static final AtomicLong depthBytes = new AtomicLong();
    private static long statSyncNanos;
    private static long statSyncMaxNanos;

    private PLZTexturePager() {
    }

    public static final class Page {
        final PLZTextureIDAccess tex;
        final String pack;
        final String name;
        final int flags;
        final boolean alpha;
        final int width;
        final int height;
        final long key;
        final Path cacheFile;
        final AtomicInteger state = new AtomicInteger(ABSENT);
        volatile PLZTextureBlob blob;
        volatile ImageData image;
        volatile BooleanGrid mask;
        volatile long lastUse;
        volatile boolean cached;
        volatile byte[] depth;
        volatile boolean pinned;
        volatile long retryAt;
        volatile long maskRetryAt;
        volatile int failures;
        boolean useCache = true;
        boolean compressing;
        long heldBytes;
        int glBytes;

        Page(PLZTextureIDAccess tex, String pack, String name, int flags, boolean alpha, int width, int height, long key, Path cacheFile) {
            this.tex = tex;
            this.pack = pack;
            this.name = name;
            this.flags = flags;
            this.alpha = alpha;
            this.width = width;
            this.height = height;
            this.key = key;
            this.cacheFile = cacheFile;
        }
    }

    /** Takes over a pack page that is about to be read in full. False leaves it to the game. */
    public static boolean adopt(PLZTextureIDAccess tex, String pack, String pageName, int flags) {
        if (!PLZPerf.TEXTURE_PAGING
            || (flags & FLAG_MAX_SIZE) != 0
            || (flags & FLAG_MIPMAPS) == 0 && BOOT_PACKS.contains(pack)
            || !(GameWindow.fileSystem instanceof PLZFileSystemImplAccess fs)) {
            return false;
        }

        PLZTexturePackAccess device = fs.plzPackDevice(pack);
        long size = device == null ? 0L : device.plzPageSize(pageName);
        int width = (int) (size >>> 32);
        int height = (int) size;
        if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
            return false;
        }

        if (PLZPerf.COMPRESS_TEXTURES && (flags & FLAG_MIPMAPS) != 0 && !pack.endsWith(".floor")) {
            flags |= FLAG_COMPRESS;
        }
        File packFile = new File(device.plzFileName());
        long key = mix(mix(mix(packFile.length(), packFile.lastModified()), flags), glKey());
        String fileName = Long.toHexString(mix(hash(packFile.getPath()), hash(pageName))) + SUFFIX;
        Path cacheFile = cacheRoot().resolve(fileName.substring(0, 2)).resolve(fileName);
        boolean alpha = GameWindow.fileSystem.getTexturePackAlpha(pack, pageName);
        Page page = new Page(tex, pack, pageName, flags, alpha, width, height, key, cacheFile);
        page.useCache = (flags & FLAG_COMPRESS) != 0;
        pages.put(pack + "/" + pageName, page);
        tex.plzAdopt(page, width, height);
        return true;
    }

    /** Model textures are compressed whatever the game option says; interface images keep the option. */
    public static int looseFlags(int flags) {
        return PLZPerf.LOOSE_PAGING && PLZPerf.COMPRESS_TEXTURES && (flags & FLAG_MAX_SIZE) != 0 ? flags | FLAG_COMPRESS : flags;
    }

    /** What the game itself uploads for an image that is compressed in the background afterwards. */
    public static int rawFlags(int flags) {
        return glKey() != 0L && canCompress ? flags & ~FLAG_COMPRESS : flags;
    }

    /** Loose image files: 0 leaves it to the game, 1 is ready now, 2 loads the usual way and is taken over once uploaded. */
    public static int adoptLoose(PLZTextureIDAccess tex, String path, int flags) {
        if (!PLZPerf.LOOSE_PAGING || (flags & FLAG_NO_PIXELS) != 0 || !path.regionMatches(true, path.length() - 4, ".png", 0, 4)) {
            return 0;
        }

        File file = new File(path);
        long size = pngSize(file);
        int width = (int) (size >>> 32);
        int height = (int) size;
        if (width <= 0 || height <= 0 || width > 16384 || height > 16384) {
            return 0;
        }

        int max = (flags & FLAG_MAX_SIZE) != 0 ? Core.getInstance().getMaxTextureSizeFromFlags(flags) : Integer.MAX_VALUE;
        int shift = 0;
        while (Math.max(PZMath.smallestEncompassingPowerOfTwo(width), PZMath.smallestEncompassingPowerOfTwo(height)) >> shift > max) {
            shift++;
        }
        long key = mix(mix(mix(mix(file.length(), file.lastModified()), flags), max), glKey());
        String fileName = Long.toHexString(mix(hash(path), 0x4C4F4F5345L)) + SUFFIX;
        Path cacheFile = cacheRoot().resolve(fileName.substring(0, 2)).resolve(fileName);
        Page page = new Page(tex, LOOSE, path, flags, false, width >> shift, height >> shift, key, cacheFile);
        page.useCache = (flags & FLAG_COMPRESS) != 0;
        if (width <= SMALL && height <= SMALL) {
            page.useCache = false;
            tex.plzAdopt(page, page.width, page.height);
            loosePages.incrementAndGet();
            return 1;
        }
        if (PLZPerf.TEXTURE_CACHE && page.useCache && PLZTextureBlob.matches(cacheFile, key)) {
            page.cached = true;
            tex.plzAdopt(page, page.width, page.height);
            loosePages.incrementAndGet();
            prefetch(page);
            return 1;
        }
        tex.plzTakeOverLater(page);
        return 2;
    }

    /** Render thread, right after the game uploaded a loose image: from here on it can leave video memory again. */
    public static boolean takeOver(Page page, int width, int height, int widthHw, int heightHw) {
        if (page.width != width || page.height != height) {
            return false;
        }
        int levels = (page.flags & FLAG_MIPMAPS) != 0 ? 32 - Integer.numberOfLeadingZeros(Math.max(widthHw, heightHw)) : 1;
        PLZTextureBlob packed = page.useCache && !canCompress ? PLZTextureBlob.readBack(widthHw, heightHw, levels) : null;
        page.glBytes = packed != null ? packed.bytes() : levels > 1 ? widthHw * heightHw / 3 * 16 : widthHw * heightHw * 4;
        page.state.set(RESIDENT);
        page.lastUse = now;
        resident.add(page);
        residentBytes += page.glBytes;
        loosePages.incrementAndGet();
        if (packed != null) {
            store(page, packed);
        } else if (page.useCache && canCompress) {
            compressLater(page);
        }
        return true;
    }

    private static long pngSize(File file) {
        byte[] head = new byte[512];
        int n;
        try (FileInputStream in = new FileInputStream(file)) {
            n = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            return 0L;
        }
        ByteBuffer b = ByteBuffer.wrap(head);
        if (n < 33 || b.getLong(0) != 0x89504E470D0A1A0AL) {
            return 0L;
        }
        for (int at = 33; at + 8 <= n; ) {
            int type = b.getInt(at + 4);
            if (type == PNG_ACTL) {
                return 0L;
            }
            int length = b.getInt(at);
            if (type == PNG_IDAT || length < 0 || length > n) {
                break;
            }
            at += 12 + length;
        }
        return (long) b.getInt(16) << 32 | b.getInt(20);
    }

    /** A depth texture whose pixels arrive later through setDepth. */
    public static Texture depthTexture(String name, int width, int height) {
        Texture texture = new Texture(width, height, name, FLAG_NO_PIXELS);
        PLZTextureIDAccess tex = (PLZTextureIDAccess) (Object) texture.getTextureId();
        Page page = new Page(tex, "depth", name, 3, false, width, height, 0L, null);
        page.depth = new byte[0];
        tex.plzAdopt(page, width, height);
        if (tex.plzGlId() != -1) {
            RenderThread.invokeOnRenderContext(() -> dropGl(page));
        }
        depthPages.incrementAndGet();
        return texture;
    }

    public static void setDepth(Texture texture, byte[] pixels) {
        Page page = ((PLZTextureIDAccess) (Object) texture.getTextureId()).plzPage();
        Deflater deflater = new Deflater(Deflater.BEST_SPEED, true);
        deflater.setInput(pixels);
        deflater.finish();
        byte[] out = new byte[pixels.length + 64];
        int n = deflater.deflate(out);
        deflater.end();
        page.depth = Arrays.copyOf(out, n);
        depthBytes.addAndGet(n);
        if (page.state.get() == RESIDENT) {
            RenderThread.invokeOnRenderContext(() -> {
                if (page.state.get() == RESIDENT) {
                    drop(page);
                    resident.remove(page);
                    afterDrop();
                }
            });
        }
    }

    /** Render thread only. After this the page has a GL texture, unless its file is unreadable. */
    public static void ensure(Page page) {
        page.lastUse = now;
        if (page.state.get() == RESIDENT || page.state.get() == FAILED || waitsForRetry(page)) {
            return;
        }

        if (page.depth != null) {
            while (page.state.get() != RESIDENT && page.state.get() != FAILED) {
                uploadDepth(page);
            }
            Texture.lastTextureID = -1;
            return;
        }

        long start = System.nanoTime();
        if (page.state.compareAndSet(ABSENT, DECODING) || page.state.compareAndSet(QUEUED, DECODING)) {
            decode(page, page.width * page.height <= SMALL * SMALL);
        } else {
            synchronized (page) {
                while (page.state.get() == DECODING) {
                    try {
                        page.wait(50L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        upload(page);
        // Otherwise the game's bind takes the texture as already set up and skips its filtering.
        Texture.lastTextureID = -1;
        long took = System.nanoTime() - start;
        statSync++;
        if (PLZPerf.STATS && took > 4_000_000L) {
            DebugType.Mod.println("PLZ sync: " + took / 100000 / 10.0F + " ms " + page.pack + "/" + page.name + " " + page.width + "x" + page.height + " cached=" + page.cached);
        }
        statSyncNanos += took;
        statSyncMaxNanos = Math.max(statSyncMaxNanos, took);
    }

    /** Game code off the render thread draws only when the id is set, so such a texture has to stay loaded. */
    public static void pin(Page page) {
        page.pinned = true;
        if (page.state.get() != RESIDENT && page.state.get() != FAILED && !waitsForRetry(page)) {
            RenderThread.invokeOnRenderContext(() -> ensure(page));
        }
    }

    private static boolean waitsForRetry(Page page) {
        return page.failures > 0 && now < page.retryAt;
    }

    /** The game is reloading or destroying this texture itself. */
    public static void forget(Page page) {
        pages.remove(page.pack + "/" + page.name, page);
        int was = page.state.getAndSet(FAILED);
        if (was == RESIDENT) {
            RenderThread.invokeOnRenderContext(() -> {
                residentBytes -= page.glBytes;
                resident.remove(page);
            });
        } else if (was == DECODED) {
            release(page);
        }
    }

    public static void prefetch(Texture texture) {
        if (texture == null || texture.getTextureId() == null) {
            return;
        }
        Page page = ((PLZTextureIDAccess) (Object) texture.getTextureId()).plzPage();
        if (page != null) {
            prefetch(page);
        }
    }

    private static void prefetch(Page page) {
        page.lastUse = now;
        if (!waitsForRetry(page) && page.state.compareAndSet(ABSENT, QUEUED)) {
            inFlight.incrementAndGet();
            workers().execute(() -> runQueued(page));
        }
    }

    public static void prefetch(IsoChunk chunk) {
        if (!PLZPerf.TEXTURE_PAGING) {
            return;
        }
        for (int z = chunk.minLevel; z <= chunk.maxLevel; z++) {
            for (int y = 0; y < 8; y++) {
                for (int x = 0; x < 8; x++) {
                    IsoGridSquare sq = chunk.getGridSquare(x, y, z);
                    if (sq != null) {
                        for (int i = 0; i < sq.getObjects().size(); i++) {
                            prefetch(sq.getObjects().get(i));
                        }
                    }
                }
            }
        }
    }

    private static void prefetch(IsoObject object) {
        prefetch(object.sprite);
        prefetch(object.overlaySprite);
        ArrayList<IsoSpriteInstance> attached = object.attachedAnimSprite;
        if (attached != null) {
            for (int i = 0; i < attached.size(); i++) {
                prefetch(attached.get(i).parentSprite);
            }
        }
    }

    private static void prefetch(IsoSprite sprite) {
        if (sprite != null) {
            prefetch(sprite.texture);
        }
    }

    /** The loading screen waits on this, so the first frame in the world has its tiles. */
    public static boolean busy() {
        return inFlight.get() > 0;
    }

    /** Game thread, once a frame. */
    public static void tick() {
        now = System.currentTimeMillis();
        long tick = System.nanoTime();
        frameNanos = tick - lastTick;
        lastTick = tick;
        PLZPackedClip.sweep(now);
        if (PLZPerf.STATS) {
            PLZPerfStats.frame();
        }
        if (redraw) {
            redraw = false;
            redrawChunks();
        }
        if (!tickQueued && (!uploads.isEmpty() || residentBytes > BUDGET)) {
            tickQueued = true;
            RenderThread.queueInvokeOnRenderContext(PLZTexturePager::renderTick);
        }
    }

    private static void redrawChunks() {
        if (!GameWindow.isIngameState() || IsoWorld.instance.currentCell == null) {
            return;
        }
        IsoChunkMap map = IsoWorld.instance.currentCell.chunkMap[0];
        for (int y = 0; y < IsoChunkMap.chunkGridWidth; y++) {
            for (int x = 0; x < IsoChunkMap.chunkGridWidth; x++) {
                IsoChunk chunk = map.getChunk(x, y);
                if (chunk != null) {
                    chunk.getRenderLevels(0).invalidateAll(FBORenderChunk.DIRTY_REDRAW);
                }
            }
        }
    }

    public static Mask mask(Page page, int x, int y, int width, int height) {
        if (!page.alpha) {
            return null;
        }
        BooleanGrid grid = page.mask;
        if (grid == null) {
            if (now < page.maskRetryAt) {
                return null;
            }
            grid = page.cached ? PLZTextureBlob.readMask(page.cacheFile, page.key) : null;
            if (grid == null) {
                grid = decodeMask(page);
                if (grid == null) {
                    page.maskRetryAt = System.currentTimeMillis() + 30000L;
                }
            }
            page.mask = grid;
        }
        return grid == null ? null : new Mask(grid, x, y, width, height);
    }

    private static void renderTick() {
        tickQueued = false;
        long start = System.nanoTime();
        Page page;
        long limit = GameWindow.isIngameState() ? uploadNanos(frameNanos) : UPLOAD_NANOS_SLOW;
        while ((page = uploads.poll()) != null) {
            inFlight.decrementAndGet();
            if (page.state.get() == DECODED) {
                upload(page);
                statAsync++;
            }
            if (System.nanoTime() - start > limit) {
                break;
            }
        }
        if (residentBytes > BUDGET && now >= nextEvict) {
            nextEvict = now + 500L;
            evict();
        }
    }

    /** A tenth of the frame: a fixed share would let finished pages pile up while the frame rate is low. */
    static long uploadNanos(long frame) {
        return Math.clamp(frame / 10L, UPLOAD_NANOS, UPLOAD_NANOS_SLOW);
    }

    private static void evict() {
        long target = BUDGET - BUDGET / 10;
        List<Page> idle = new ArrayList<>();
        for (Page page : resident) {
            if (!page.pinned && now - page.lastUse > MIN_IDLE_MS) {
                idle.add(page);
            }
        }
        idle.sort(Comparator.comparingLong(p -> p.lastUse));
        int done = 0;
        for (Page page : idle) {
            if (residentBytes <= target) {
                break;
            }
            drop(page);
            done++;
        }
        if (done > 0) {
            statEvicted += done;
            resident.removeIf(p -> p.state.get() != RESIDENT);
            afterDrop();
        }
    }

    private static void drop(Page page) {
        dropGl(page);
        residentBytes -= page.glBytes;
        page.glBytes = 0;
        if (page.cached) {
            page.mask = null;
        }
        page.state.set(ABSENT);
    }

    private static void dropGl(Page page) {
        int id = page.tex.plzGlId();
        page.tex.plzClearGlId();
        GL11.glDeleteTextures(id);
    }

    private static void afterDrop() {
        Texture.lastTextureID = -1;
        SpriteRenderer.ringBuffer.restoreBoundTextures = true;
    }

    private static void runQueued(Page page) {
        try {
            while (decodedBytes.get() > DECODED_LIMIT && page.state.get() == QUEUED) {
                Thread.sleep(2L);
            }
            if (page.useCache && !page.cached && canCompress && !PLZTextureBlob.matches(page.cacheFile, page.key)) {
                compressors().execute(() -> decodeQueued(page));
                return;
            }
            decodeQueued(page);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            inFlight.decrementAndGet();
        }
    }

    private static void decodeQueued(Page page) {
        try {
            while (decodedBytes.get() > DECODED_LIMIT && page.state.get() == QUEUED) {
                Thread.sleep(2L);
            }
            if (page.state.compareAndSet(QUEUED, DECODING)) {
                decode(page, true);
                if (page.state.get() == DECODED) {
                    uploads.add(page);
                    return;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        inFlight.decrementAndGet();
    }

    private static void decode(Page page, boolean compress) {
        boolean ok = false;
        page.heldBytes = 0L;
        try {
            PLZTextureBlob blob = PLZPerf.TEXTURE_CACHE && page.useCache ? PLZTextureBlob.read(page.cacheFile, page.key) : null;
            if (blob != null) {
                page.blob = blob;
                page.cached = true;
                page.heldBytes = blob.bytes();
                statCacheHit++;
                markUsed(page.cacheFile);
            } else {
                page.image = readImage(page, page.alpha);
                page.mask = page.image.mask;
                long bytes = 4L * page.image.getWidthHW() * page.image.getHeightHW();
                if (compress && (page.flags & FLAG_COMPRESS) != 0 && canCompress) {
                    page.blob = compress(page, page.image);
                    bytes = page.blob.bytes();
                    page.image.dispose();
                    page.image = null;
                }
                page.heldBytes = bytes;
            }
            decodedBytes.addAndGet(page.heldBytes);
            if (page.failures > 0) {
                page.failures = 0;
                redraw = true;
            }
            ok = true;
        } catch (Throwable t) {
            if (page.failures == 0) {
                DebugType.Mod.error("PLZ: texture page " + page.pack + "/" + page.name + " could not be read, trying again shortly: " + t);
            }
            failed(page);
        }
        synchronized (page) {
            if (!ok) {
                release(page);
                page.state.compareAndSet(DECODING, ABSENT);
            } else if (!page.state.compareAndSet(DECODING, DECODED)) {
                release(page);
            }
            page.notifyAll();
        }
    }

    private static void failed(Page page) {
        page.retryAt = System.currentTimeMillis() + (RETRY_MS << Math.min(page.failures, 5));
        page.failures++;
    }

    private static void release(Page page) {
        PLZTextureBlob blob = page.blob;
        ImageData image = page.image;
        page.blob = null;
        page.image = null;
        if (blob != null || image != null) {
            decodedBytes.addAndGet(-page.heldBytes);
        }
        if (blob != null) {
            blob.free();
        }
        if (image != null) {
            image.dispose();
        }
    }

    private static ImageData readImage(Page page, boolean withMask) throws Exception {
        try (InputStream in = open(page)) {
            ImageData image = new ImageData(in, withMask);
            try {
                if (page.pack == LOOSE) {
                    image = page.tex.plzLimit(image, page.flags);
                }
                if ((page.flags & FLAG_MIPMAPS) != 0) {
                    image.initMipMaps();
                }
            } catch (Throwable t) {
                image.dispose();
                throw t;
            }
            return image;
        }
    }

    private static PLZTextureBlob compress(Page page, ImageData image) {
        PLZTextureBlob blob = PLZTextureBlob.compress(image, (page.flags & FLAG_MIPMAPS) != 0 ? image.getMipMapCount() : 1);
        if (page.useCache) {
            save(page, blob);
        }
        statCompressed.incrementAndGet();
        return blob;
    }

    /** Render thread. The page is on screen uncompressed; swap in the compressed copy once a worker has made it. */
    private static void compressLater(Page page) {
        if (!page.compressing) {
            page.compressing = true;
            compressors().execute(() -> {
                PLZTextureBlob blob = null;
                ImageData image = null;
                try {
                    image = readImage(page, false);
                    blob = compress(page, image);
                } catch (Throwable t) {
                    DebugType.Mod.error("PLZ: " + page.pack + "/" + page.name + " could not be compressed: " + t);
                } finally {
                    if (image != null) {
                        image.dispose();
                    }
                }
                PLZTextureBlob done = blob;
                RenderThread.queueInvokeOnRenderContext(() -> swapIn(page, done));
            });
        }
    }

    private static void swapIn(Page page, PLZTextureBlob blob) {
        page.compressing = false;
        if (blob == null) {
            return;
        }
        if (page.state.get() == RESIDENT) {
            dropGl(page);
            residentBytes -= page.glBytes;
            uploadBlob(page, blob);
            residentBytes += page.glBytes;
        }
        blob.free();
    }

    private static InputStream open(Page page) throws IOException {
        return page.pack == LOOSE
            ? new BufferedInputStream(new FileInputStream(page.name))
            : GameWindow.fileSystem.openStream(GameWindow.fileSystem.getTexturePackDevice(page.pack), page.name);
    }

    private static BooleanGrid decodeMask(Page page) {
        try (InputStream in = GameWindow.fileSystem.openStream(GameWindow.fileSystem.getTexturePackDevice(page.pack), page.name)) {
            ImageData image = new ImageData(in, true);
            BooleanGrid grid = image.mask;
            image.dispose();
            return grid;
        } catch (Exception e) {
            DebugType.Mod.error("PLZ: click mask of " + page.pack + "/" + page.name + " could not be read: " + e);
            return null;
        }
    }

    private static void upload(Page page) {
        if (!page.state.compareAndSet(DECODED, RESIDENT)) {
            return;
        }

        PLZTextureBlob blob = page.blob;
        ImageData image = page.image;
        page.blob = null;
        page.image = null;
        decodedBytes.addAndGet(-page.heldBytes);
        if (blob != null) {
            uploadBlob(page, blob);
            blob.free();
        } else {
            int levels = (page.flags & FLAG_MIPMAPS) != 0 ? image.getMipMapCount() : 1;
            int widthHw = image.getWidthHW();
            int heightHw = image.getHeightHW();
            page.tex.plzUploadImage(image, rawFlags(page.flags));
            page.glBytes = levels > 1 ? widthHw * heightHw / 3 * 16 : widthHw * heightHw * 4;
            if (canCompress && (page.flags & FLAG_COMPRESS) != 0) {
                compressLater(page);
            }
            PLZTextureBlob packed = page.useCache && !canCompress ? PLZTextureBlob.readBack(widthHw, heightHw, levels) : null;
            if (packed != null) {
                page.glBytes = packed.bytes();
                store(page, packed);
            }
        }
        resident.add(page);
        residentBytes += page.glBytes;
        page.lastUse = now;
    }

    private static void uploadBlob(Page page, PLZTextureBlob blob) {
        int id = GL11.glGenTextures();
        page.tex.plzSetUploaded(id, blob.internalFormat);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, Texture.lastTextureID = id);
        SpriteRenderer.ringBuffer.restoreBoundTextures = true;
        setParameters(page);
        blob.upload();
        page.glBytes = blob.bytes();
    }

    private static void uploadDepth(Page page) {
        byte[] packed = page.depth;
        ByteBuffer pixels = MemoryUtil.memAlloc(page.width * page.height);
        try {
            byte[] raw = new byte[pixels.capacity()];
            Inflater inflater = new Inflater(true);
            inflater.setInput(packed);
            inflater.inflate(raw);
            inflater.end();
            pixels.put(raw).flip();
            int id = GL11.glGenTextures();
            page.tex.plzSetUploaded(id, GL11.GL_RED);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, Texture.lastTextureID = id);
            SpriteRenderer.ringBuffer.restoreBoundTextures = true;
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RED, page.width, page.height, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, pixels);
            page.glBytes = page.width * page.height;
            page.state.set(RESIDENT);
            resident.add(page);
            residentBytes += page.glBytes;
            statDepth++;
            if (page.depth != packed) {
                drop(page);
                resident.remove(page);
            }
        } catch (DataFormatException e) {
            page.state.set(FAILED);
            DebugType.Mod.error("PLZ: " + page.name + " could not be unpacked: " + e);
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private static void setParameters(Page page) {
        int wrap = (page.flags & 32) != 0 ? 33071 : GL11.GL_REPEAT;
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, page.tex.plzMinFilter());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, page.tex.plzMagFilter());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, wrap);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, wrap);
    }

    private static void store(Page page, PLZTextureBlob blob) {
        compressors().execute(() -> {
            save(page, blob);
            blob.free();
        });
    }

    private static void save(Page page, PLZTextureBlob blob) {
        if (!PLZPerf.TEXTURE_CACHE) {
            return;
        }
        BooleanGrid mask = page.mask;
        try {
            if (roomOnDisk()) {
                blob.write(page.cacheFile, page.key, mask, page.width, page.height);
                page.cached = true;
                if (page.mask == mask) {
                    page.mask = null;
                }
            }
        } catch (IOException e) {
            DebugType.Mod.warn("PLZ: texture cache write failed: " + e);
        }
    }

    private static void markUsed(Path file) {
        try {
            long now = System.currentTimeMillis();
            if (now - Files.getLastModifiedTime(file).toMillis() > TimeUnit.DAYS.toMillis(7)) {
                Files.setLastModifiedTime(file, FileTime.fromMillis(now));
            }
        } catch (IOException e) {
            DebugType.Mod.debugln("PLZ: could not date " + file);
        }
    }

    /** Pages of removed mods would stay on disk forever. */
    static void dropUnusedCache() {
        if (!PLZPerf.TEXTURE_CACHE) {
            return;
        }
        long now = System.currentTimeMillis();
        TreeMap<Long, List<Path>> byAge = new TreeMap<>();
        long total = 0L;
        try (Stream<Path> files = Files.walk(cacheRoot(), 2)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String name = file.getFileName().toString();
                boolean leftover = name.endsWith(".tmp");
                if (!leftover && !name.endsWith(SUFFIX) || !Files.isRegularFile(file)) {
                    continue;
                }
                long written = Files.getLastModifiedTime(file).toMillis();
                if (now - written > TimeUnit.DAYS.toMillis(leftover ? 1 : 30)) {
                    Files.deleteIfExists(file);
                } else if (!leftover) {
                    total += Files.size(file);
                    byAge.computeIfAbsent(written, k -> new ArrayList<>()).add(file);
                }
            }
            for (List<Path> oldest : byAge.values()) {
                for (Path file : oldest) {
                    if (total <= MAX_CACHE) {
                        return;
                    }
                    total -= Files.size(file);
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException | UncheckedIOException e) {
            DebugType.Mod.warn("PLZ: texture cache clean-up stopped: " + e);
        }
    }

    private static synchronized boolean roomOnDisk() throws IOException {
        if (diskChecks++ % 32 == 0) {
            Path root = cacheRoot();
            Files.createDirectories(root);
            boolean room = Files.getFileStore(root).getUsableSpace() > MIN_FREE_DISK;
            if (!room && diskHasRoom) {
                DebugType.Mod.println("PLZ: under 3 GB of disk space left, texture cache writes are paused");
            }
            diskHasRoom = room;
        }
        return diskHasRoom;
    }

    private static ThreadPoolExecutor workers() {
        ThreadPoolExecutor e = workers;
        if (e == null) {
            synchronized (PLZTexturePager.class) {
                e = workers;
                if (e == null) {
                    workers = e = pool(2, "plz-texture-");
                }
            }
        }
        return e;
    }

    private static ThreadPoolExecutor compressors() {
        ThreadPoolExecutor e = compressors;
        if (e == null) {
            synchronized (PLZTexturePager.class) {
                e = compressors;
                if (e == null) {
                    compressors = e = pool(PLZPerf.TEXTURE_THREADS, "plz-texture-compress-");
                }
            }
        }
        return e;
    }

    private static ThreadPoolExecutor pool(int width, String name) {
        ThreadPoolExecutor e = new ThreadPoolExecutor(width, width, 10L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, name + threadIndex.getAndIncrement());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
        e.allowCoreThreadTimeOut(true);
        return e;
    }

    private static Path cacheRoot() {
        Path root = cacheRoot;
        if (root == null) {
            cacheRoot = root = Path.of(ZomboidFileSystem.instance.getCacheDirSub("plz-texture-cache"));
        }
        return root;
    }

    private static long glKey() {
        long key = glKey;
        if (key == 0L) {
            String[] driver = new String[1];
            RenderThread.invokeOnRenderContext(() -> {
                canCompress = GL.getCapabilities().GL_EXT_texture_compression_s3tc && PLZTextureBlob.compressorLoads();
                driver[0] = canCompress ? "dxt" : GL11.glGetString(GL11.GL_RENDERER) + "|" + GL11.glGetString(GL11.GL_VERSION);
            });
            glKey = key = hash(driver[0]) | 1L;
        }
        return key;
    }

    private static long hash(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h = (h ^ s.charAt(i)) * 0x100000001b3L;
        }
        return h;
    }

    private static long mix(long a, long b) {
        long h = (a ^ b * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        return h ^ h >>> 31;
    }

    public static String describe() {
        return "pages=" + pages.size() + " resident=" + resident.size() + " residentMB=" + (residentBytes >> 20)
            + " budgetMB=" + (BUDGET >> 20) + " sync=" + statSync + " syncMsAvg=" + (statSync == 0 ? 0 : statSyncNanos / statSync / 1000 / 1000.0F)
            + " compressed=" + statCompressed.get() + " syncMsMax=" + statSyncMaxNanos / 1000 / 1000.0F + " async=" + statAsync + " cacheHits=" + statCacheHit
            + " loose=" + loosePages.get() + " depthTiles=" + depthPages.get() + " depthPackedMB=" + (depthBytes.get() >> 20) + " depthUploads=" + statDepth
            + " evicted=" + statEvicted + " inFlight=" + inFlight.get();
    }
}
