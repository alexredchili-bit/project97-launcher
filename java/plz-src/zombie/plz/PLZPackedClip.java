package zombie.plz;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.lwjgl.util.vector.Quaternion;
import org.lwjgl.util.vector.Vector3f;
import zombie.core.skinnedmodel.animation.AnimationClip;
import zombie.core.skinnedmodel.animation.Keyframe;

/** An animation's keyframes as deflated numbers. Keyframe objects exist only for bones that are playing. */
public final class PLZPackedClip {
    private static final int SLOTS = 60;
    private static final int STRIDE = 7;
    private static final int IDLE_SECONDS = 20;
    private static final Keyframe[] NONE = new Keyframe[0];

    private static final ConcurrentHashMap<List<String>, String[]> nameSets = new ConcurrentHashMap<>();
    private static final ArrayList<PLZPackedClip> inflated = new ArrayList<>();
    private static final AtomicLong packedBytes = new AtomicLong();
    private static final AtomicLong packedClips = new AtomicLong();
    private static final Field SLOTS_FIELD = slotsField();
    private static volatile Object emptySlot;
    private static final AtomicLong keptClips = new AtomicLong();
    private static volatile int second;

    private final byte[] deflated;
    private final int numbers;
    // Per track: slot, bone, frame count, then where times, positions, rotations and scales start. Negative means one value for every frame.
    private final int[] tracks;
    private final String[] names;
    // Where each packed frame stood in the imported clip. Null when it was already grouped by bone.
    private final int[] order;
    private final int frames;
    private final boolean keepLastFrame;
    private volatile float[] data;
    private volatile AtomicReferenceArray<Keyframe[]> live;
    private int lastUse;

    private PLZPackedClip(float[] data, int numbers, int[] tracks, String[] names, int[] order, int frames, boolean keepLastFrame) {
        this.deflated = PLZFloats.deflate(data, numbers);
        this.numbers = numbers;
        this.tracks = tracks;
        this.names = names;
        this.order = order;
        this.frames = frames;
        this.keepLastFrame = keepLastFrame;
    }

    public static void shareEmptySlots(AnimationClip clip) {
        if (SLOTS_FIELD == null) {
            return;
        }
        try {
            Object[] slots = (Object[]) SLOTS_FIELD.get(clip);
            if (emptySlot == null) {
                emptySlot = slots[0];
            }
            Arrays.fill(slots, emptySlot);
        } catch (IllegalAccessException e) {
            return;
        }
    }

    private static Field slotsField() {
        try {
            Field f = AnimationClip.class.getDeclaredField("keyFramesByBoneIndex");
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Null when the clip holds something this format cannot give back exactly. */
    public static PLZPackedClip pack(Keyframe[] all, Keyframe[][] bySlot, boolean keepLastFrame) {
        if (!PLZPerf.PACKED_ANIMATIONS || all.length == 0) {
            return null;
        }
        PLZPackedClip packed = tryPack(all, bySlot, keepLastFrame);
        if (packed == null) {
            keptClips.incrementAndGet();
        } else {
            packedBytes.addAndGet(packed.deflated.length + 4L * packed.tracks.length + (packed.order == null ? 0L : 4L * packed.order.length) + 100L);
            packedClips.incrementAndGet();
        }
        return packed;
    }

    private static PLZPackedClip tryPack(Keyframe[] all, Keyframe[][] bySlot, boolean keepLastFrame) {
        int bones = 0;
        for (Keyframe k : all) {
            if (k == null || k.position == null || k.rotation == null || k.scale == null || k.bone < 0 || k.bone > 4096) {
                return null;
            }
            bones = Math.max(bones, k.bone + 1);
        }

        // The game groups by the bone numbers it read first, and text animations are renumbered after that.
        int[] slotOf = new int[bones];
        Arrays.fill(slotOf, -1);
        for (int slot = 0; slot < bySlot.length; slot++) {
            for (Keyframe k : bySlot[slot]) {
                if (k == null || k.bone < 0 || k.bone >= bones || slotOf[k.bone] != -1 && slotOf[k.bone] != slot) {
                    return null;
                }
                slotOf[k.bone] = slot;
            }
        }

        int[] starts = new int[bones + 1];
        for (Keyframe k : all) {
            starts[k.bone + 1]++;
        }
        int count = 0;
        for (int bone = 0; bone < bones; bone++) {
            count += starts[bone + 1] > 0 ? 1 : 0;
            starts[bone + 1] += starts[bone];
        }
        int[] order = new int[all.length];
        int[] next = Arrays.copyOf(starts, bones);
        boolean moved = false;
        for (int i = 0; i < all.length; i++) {
            int to = next[all[i].bone]++;
            order[to] = i;
            moved |= to != i;
        }

        int[] tracks = new int[count * STRIDE];
        String[] names = new String[count];
        float[] out = new float[all.length * 11];
        int size = 0;
        int t = 0;
        int covered = 0;
        for (int bone = 0; bone < bones; bone++) {
            int start = starts[bone];
            int n = starts[bone + 1] - start;
            if (n == 0) {
                continue;
            }

            Keyframe[] f = new Keyframe[n];
            for (int i = 0; i < n; i++) {
                f[i] = all[order[start + i]];
                if (!Objects.equals(f[i].boneName, f[0].boneName)) {
                    return null;
                }
            }
            int slot = slotOf[bone];
            if (slot >= 0) {
                Keyframe[] game = bySlot[slot];
                if (game.length != (keepLastFrame || n < 2 ? n : n - 1)) {
                    return null;
                }
                for (int i = 0; i < game.length; i++) {
                    if (game[i] != f[i]) {
                        return null;
                    }
                }
                covered++;
            }

            int at = t * STRIDE;
            names[t] = f[0].boneName;
            tracks[at] = slot;
            tracks[at + 1] = bone;
            tracks[at + 2] = n;

            int same = sharedTimes(f, tracks, t, out);
            tracks[at + 3] = same >= 0 ? same : size;
            if (same < 0) {
                for (Keyframe k : f) {
                    out[size++] = k.time;
                }
            }

            boolean samePos = true;
            boolean sameRot = true;
            boolean sameScale = true;
            for (int i = 1; i < n; i++) {
                samePos &= same(f[i].position, f[0].position);
                sameRot &= same(f[i].rotation, f[0].rotation);
                sameScale &= same(f[i].scale, f[0].scale);
            }
            tracks[at + 4] = samePos ? -1 - size : size;
            for (int i = 0; i < (samePos ? 1 : n); i++) {
                size = put(out, size, f[i].position);
            }
            tracks[at + 5] = sameRot ? -1 - size : size;
            for (int i = 0; i < (sameRot ? 1 : n); i++) {
                Quaternion q = f[i].rotation;
                out[size++] = q.x;
                out[size++] = q.y;
                out[size++] = q.z;
                out[size++] = q.w;
            }
            tracks[at + 6] = sameScale ? -1 - size : size;
            for (int i = 0; i < (sameScale ? 1 : n); i++) {
                size = put(out, size, f[i].scale);
            }
            t++;
        }

        for (Keyframe[] slot : bySlot) {
            covered -= slot.length > 0 ? 1 : 0;
        }
        if (covered != 0) {
            return null;
        }
        String[] shared = nameSets.computeIfAbsent(Arrays.asList(names), k -> names);
        return new PLZPackedClip(out, size, tracks, shared, moved ? order : null, all.length, keepLastFrame);
    }

    public Keyframe[] boneFrames(int bone) {
        AtomicReferenceArray<Keyframe[]> l = this.live;
        Keyframe[] found = l == null ? null : l.get(bone);
        if (found == null) {
            return this.inflate(bone);
        }
        if (this.lastUse != second) {
            this.lastUse = second;
        }
        return found;
    }

    /** Every frame in import order, built fresh: for tools and one-off reads. */
    public Keyframe[] allFrames() {
        Keyframe[] all = new Keyframe[this.frames];
        int at = 0;
        for (int t = 0; t < this.names.length; t++) {
            Keyframe[] track = this.build(t, true);
            for (Keyframe k : track) {
                all[this.order == null ? at : this.order[at]] = k;
                at++;
            }
        }
        return all;
    }

    /** The frames of every bone with this name, last frame included. */
    public Keyframe[] framesNamed(String boneName) {
        Keyframe[] found = NONE;
        for (int t = 0; t < this.names.length; t++) {
            if (this.names[t] != null && this.names[t].equalsIgnoreCase(boneName)) {
                Keyframe[] track = this.build(t, true);
                int had = found.length;
                found = Arrays.copyOf(found, had + track.length);
                System.arraycopy(track, 0, found, had, track.length);
            }
        }
        return found;
    }

    static void sweep(long nowMs) {
        int now = (int) (nowMs / 1000L);
        if (now == second) {
            return;
        }
        second = now;
        if (now % 5 != 0) {
            return;
        }
        synchronized (inflated) {
            inflated.removeIf(clip -> {
                if (now - clip.lastUse < IDLE_SECONDS) {
                    return false;
                }
                clip.live = null;
                clip.data = null;
                return true;
            });
        }
    }

    static String describe() {
        int playing;
        synchronized (inflated) {
            playing = inflated.size();
        }
        return "clips=" + packedClips.get() + " kept=" + keptClips.get() + " packedMB=" + (packedBytes.get() >> 20) + " playing=" + playing;
    }

    private Keyframe[] inflate(int bone) {
        AtomicReferenceArray<Keyframe[]> l;
        synchronized (inflated) {
            this.lastUse = second;
            l = this.live;
            if (l == null) {
                l = new AtomicReferenceArray<>(SLOTS);
                this.live = l;
                inflated.add(this);
            }
        }
        Keyframe[] built = NONE;
        for (int t = 0; t < this.names.length; t++) {
            if (this.tracks[t * STRIDE] == bone) {
                built = this.build(t, this.keepLastFrame);
                break;
            }
        }
        return l.compareAndSet(bone, null, built) ? built : l.get(bone);
    }

    private Keyframe[] build(int track, boolean withLast) {
        int at = track * STRIDE;
        int n = this.tracks[at + 2];
        int times = this.tracks[at + 3];
        int pos = this.tracks[at + 4];
        int rot = this.tracks[at + 5];
        int scale = this.tracks[at + 6];
        float[] d = this.data;
        if (d == null) {
            d = PLZFloats.inflate(this.deflated, this.numbers);
            // Only a clip that is playing is swept again, so only that one may hold on to its numbers.
            if (this.live != null) {
                this.data = d;
            }
        }
        Vector3f onePos = pos < 0 ? vec(d, -1 - pos) : null;
        Quaternion oneRot = rot < 0 ? quat(d, -1 - rot) : null;
        Vector3f oneScale = scale < 0 ? vec(d, -1 - scale) : null;
        Keyframe[] built = new Keyframe[withLast || n < 2 ? n : n - 1];
        for (int i = 0; i < built.length; i++) {
            Keyframe k = new Keyframe();
            k.bone = this.tracks[at + 1];
            k.boneName = this.names[track];
            k.time = d[times + i];
            k.position = onePos != null ? onePos : vec(d, pos + 3 * i);
            k.rotation = oneRot != null ? oneRot : quat(d, rot + 4 * i);
            k.scale = oneScale != null ? oneScale : vec(d, scale + 3 * i);
            built[i] = k;
        }
        return built;
    }

    private static int sharedTimes(Keyframe[] f, int[] tracks, int upTo, float[] out) {
        for (int t = upTo - 1; t >= 0; t--) {
            if (tracks[t * STRIDE + 2] != f.length) {
                continue;
            }
            int from = tracks[t * STRIDE + 3];
            int i = 0;
            while (i < f.length && Float.floatToRawIntBits(out[from + i]) == Float.floatToRawIntBits(f[i].time)) {
                i++;
            }
            if (i == f.length) {
                return from;
            }
        }
        return -1;
    }

    private static boolean same(Vector3f a, Vector3f b) {
        return a == b || a.x == b.x && a.y == b.y && a.z == b.z;
    }

    private static boolean same(Quaternion a, Quaternion b) {
        return a == b || a.x == b.x && a.y == b.y && a.z == b.z && a.w == b.w;
    }

    private static int put(float[] out, int at, Vector3f v) {
        out[at] = v.x;
        out[at + 1] = v.y;
        out[at + 2] = v.z;
        return at + 3;
    }

    private static Vector3f vec(float[] d, int at) {
        return new Vector3f(d[at], d[at + 1], d[at + 2]);
    }

    private static Quaternion quat(float[] d, int at) {
        return new Quaternion(d[at], d[at + 1], d[at + 2], d[at + 3]);
    }
}
