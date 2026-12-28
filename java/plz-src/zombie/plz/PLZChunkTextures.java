package zombie.plz;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import zombie.core.opengl.RenderThread;
import zombie.core.textures.TextureFBO;
import zombie.iso.fboRenderChunk.FBORenderChunk;
import zombie.iso.fboRenderChunk.FBORenderChunkManager;

/** Gives back map chunk textures that sat unused in the pool; the game only ever lets that pool grow. */
public final class PLZChunkTextures {
    private static final long EVERY_MS = 10000L;
    private static final int KEEP = 4;

    private static final HashMap<Integer, Integer> fewestIdle = new HashMap<>();
    private static long nextTrim;
    private static int pooled;
    private static long pooledBytes;
    private static int trimmed;

    private PLZChunkTextures() {
    }

    public static void afterRecycle(HashMap<Integer, ArrayList<FBORenderChunk>> pool) {
        if (!PLZPerf.CHUNK_TEXTURE_TRIM) {
            return;
        }
        for (Map.Entry<Integer, ArrayList<FBORenderChunk>> e : pool.entrySet()) {
            fewestIdle.merge(e.getKey(), e.getValue().size(), Math::min);
        }
        long now = System.currentTimeMillis();
        if (now < nextTrim) {
            return;
        }
        nextTrim = now + EVERY_MS;
        pooled = 0;
        pooledBytes = 0L;
        for (Map.Entry<Integer, ArrayList<FBORenderChunk>> e : pool.entrySet()) {
            ArrayList<FBORenderChunk> idle = e.getValue();
            int spare = Math.min(fewestIdle.getOrDefault(e.getKey(), 0), idle.size()) - KEEP;
            for (int i = 0; i < spare; i++) {
                destroy(idle.get(i));
            }
            if (spare > 0) {
                idle.subList(0, spare).clear();
                trimmed += spare;
            }
            fewestIdle.put(e.getKey(), idle.size());
            for (FBORenderChunk rc : idle) {
                pooled++;
                pooledBytes += bytes(rc);
            }
        }
    }

    private static void destroy(FBORenderChunk rc) {
        TextureFBO fbo = rc.fbo;
        rc.fbo = null;
        if (fbo != null) {
            RenderThread.queueInvokeOnRenderContext(fbo::destroy);
        }
    }

    private static long bytes(FBORenderChunk rc) {
        return rc.isInit ? 6L * rc.w * rc.h : 0L;
    }

    static String describe() {
        long used = 0L;
        int n = 0;
        for (FBORenderChunk rc : FBORenderChunkManager.instance.chunks.values()) {
            n++;
            used += bytes(rc);
        }
        return "chunkTex=" + n + " chunkTexMB=" + (used >> 20) + " chunkPool=" + pooled + " chunkPoolMB=" + (pooledBytes >> 20) + " chunkTrimmed=" + trimmed;
    }
}
