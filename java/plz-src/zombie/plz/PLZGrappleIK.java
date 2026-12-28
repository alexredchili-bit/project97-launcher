package zombie.plz;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.lwjgl.util.vector.Matrix4f;
import zombie.characters.IsoGameCharacter;
import zombie.core.skinnedmodel.IGrappleable;
import zombie.core.skinnedmodel.model.SkeletonBone;
import zombie.network.GameServer;

public final class PLZGrappleIK {
    public static final float DEFAULT_NEAR = 0.06F;
    public static final float DEFAULT_FAR = 0.2F;
    public static final float MUTUAL_SHARE = 0.5F;
    public static final long STALE_MS = 500L;

    private static final float WORLD_XY = 1.5F;
    private static final float WORLD_Z = 0.61237246F;
    private static final float ANCHOR_KEEP = 1.2F;
    private static final float ANCHOR_KEEP_ABS = 0.01F;
    public static final float MAX_LEAN = 0.6F;
    private static final float LEAN_REACH = 0.97F;
    private static final String SPINE_PIVOT = "bip01_spine1";
    private static final String PELVIS = "bip01_pelvis";
    private static final String SPINE_LOW = "bip01_spine";
    private static final String HEAD = "bip01_head";
    private static final float LOW_SHARE = 0.45F;
    private static final float HEAD_COUNTER = 0.4F;
    private static final float SHARE_GAIN = 1.0F;
    private static final float SHARE_MIN = 0.2F;
    public static final long LEAN_EASE_MS = 300L;
    public static final long LEAN_RESET_MS = 300L;
    public static final long LEAN_RELAX_MS = 400L;
    public static final float STILL_SPEED = 0.3F;
    private static final long SPEED_EASE_MS = 200L;
    private static final float CONTACT_ON = 0.35F;
    private static final float CONTACT_OFF = 0.25F;
    private static final float LIFT_FROM = 0.15F;
    private static final float LIFT_TO = 0.35F;
    // A body over a shoulder still dangles a foot at 0.25 and has to ride in full.
    private static final float CARRY_FROM = 0.05F;
    private static final float CARRY_TO = 0.2F;

    // Meeting faces, in model units and radians. The mouth is measured on MaleBody.x from the head bone.
    private static final float MOUTH_UP = 0.045F;
    private static final float MOUTH_FRONT = 0.068F;
    private static final float FACES_NEAR = 0.145F;
    private static final float FACES_FAR = 0.285F;
    private static final float PART_FROM = 0.80F;
    private static final float PART_TO = 0.97F;
    private static final float RISE_SHARE = 0.55F;
    private static final float SHOE_TIP = 0.37F;
    private static final float TIPTOE_MAX = 0.027F;
    private static final float CHIN_MAX = 0.35F;
    private static final float CHIN_RISE = 0.022F;
    private static final float KNEE_FROM = 0.01F;
    private static final float KNEE_SHARE = 0.3F;
    private static final float KNEE_MAX = 0.2F;
    private static final float BOW_MAX = 1.0F;
    private static final float BOW_HIPS = 0.4F;
    private static final float BOW_HEAD_COUNTER = 0.35F;
    private static final float BOW_ARMS_HANG = 0.75F;
    private static final float HIPS_BACK_MAX = 0.13F;
    private static final float HIPS_BACK_LIMIT = 0.2F;
    private static final float HIPS_FRONT_MAX = 0.06F;
    private static final float LEG_REACH = 0.997F;
    private static final float JOINED_NEAR = 0.145F;
    private static final float JOINED_FAR = 0.24F;

    public static final int INFO_WEIGHT = 0;
    public static final int INFO_DIST = 1;
    public static final int INFO_MOVE = 2;
    public static final int INFO_MUTUAL = 3;
    public static final int INFO_CLAMPED = 4;
    public static final int INFO_LEAN = 5;
    public static final int INFO_LIFT = 6;
    private static final int INFO_FIELDS = 7;

    private static final String[][] ARM = {
        { "bip01_l_upperarm", "bip01_l_forearm", "bip01_l_hand" },
        { "bip01_r_upperarm", "bip01_r_forearm", "bip01_r_hand" },
    };
    private static final String[][] LEG = {
        { "bip01_l_thigh", "bip01_l_calf", "bip01_l_foot", "bip01_l_toe0" },
        { "bip01_r_thigh", "bip01_r_calf", "bip01_r_foot", "bip01_r_toe0" },
    };

    private static volatile boolean enabled = true;
    private static volatile float freezeAt = -1.0F;
    private static final Map<String, float[]> NODES = new ConcurrentHashMap<>();

    private PLZGrappleIK() {
    }

    public static void setEnabled(boolean on) {
        enabled = on;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static final int CFG_HOLDER = 0;
    public static final int CFG_HELD = 1;
    public static final int CFG_NEAR = 2;
    public static final int CFG_FAR = 3;
    public static final int CFG_GRIPS = 4;
    public static final int CFG_POSED_HELD = 5;
    public static final int CFG_LIFT = 6;
    public static final int CFG_FACES = 7;

    private static final float[] DEFAULT_CFG = { 1.0F, 1.0F, DEFAULT_NEAR, DEFAULT_FAR, 0.0F, 0.0F, 0.0F, 0.0F };

    /** Keyed by the grappler node. near/far below zero keep the default. */
    public static void setNode(String node, boolean holder, boolean held, float near, float far) {
        if (node == null || node.isEmpty()) {
            return;
        }
        float n = near < 0.0F ? DEFAULT_NEAR : near;
        float f = far < 0.0F ? DEFAULT_FAR : far;
        NODES.put(node.toLowerCase(Locale.ROOT), new float[] { holder ? 1.0F : 0.0F, held ? 1.0F : 0.0F, n, Math.max(f, n + 1.0E-4F), 0.0F, 0.0F, 0.0F, 0.0F });
    }

    /** The held character's hands keep every contact they make, not only a hand reaching for theirs: an embrace. */
    public static void setGrips(String node, boolean grips) {
        if (node == null || node.isEmpty()) {
            return;
        }
        float[] cfg = nodeConfig(node).clone();
        cfg[CFG_GRIPS] = grips ? 1.0F : 0.0F;
        NODES.put(node.toLowerCase(Locale.ROOT), cfg);
    }

    /** The clip was posed against the held character's real, resized body, so contacts are read against that body. */
    public static void setPosedHeld(String node, boolean posed) {
        if (node == null || node.isEmpty()) {
            return;
        }
        float[] cfg = nodeConfig(node).clone();
        cfg[CFG_POSED_HELD] = posed ? 1.0F : 0.0F;
        NODES.put(node.toLowerCase(Locale.ROOT), cfg);
    }

    /** A carried partner rides the holder's resized chest; for clips posed against default bodies on both sides. */
    public static void setLift(String node, boolean lift) {
        if (node == null || node.isEmpty()) {
            return;
        }
        float[] cfg = nodeConfig(node).clone();
        cfg[CFG_LIFT] = lift ? 1.0F : 0.0F;
        NODES.put(node.toLowerCase(Locale.ROOT), cfg);
    }

    /** The faces meet as authored whatever the heights: the shorter one rises on tiptoe, the taller one bends down. */
    public static void setFaces(String node, boolean faces) {
        if (node == null || node.isEmpty()) {
            return;
        }
        float[] cfg = nodeConfig(node).clone();
        cfg[CFG_FACES] = faces ? 1.0F : 0.0F;
        NODES.put(node.toLowerCase(Locale.ROOT), cfg);
    }

    public static void clearNodes() {
        NODES.clear();
    }

    public static float[] nodeConfig(String node) {
        float[] cfg = node == null ? null : NODES.get(node.toLowerCase(Locale.ROOT));
        return cfg != null ? cfg : DEFAULT_CFG;
    }

    public static void setFreezeAt(float fraction) {
        freezeAt = fraction < 0.0F ? -1.0F : Math.min(fraction, 1.0F);
    }

    public static float getFreezeAt() {
        return freezeAt;
    }

    /** Debug hold for screenshots: a grapple pair stops advancing its clips once the shared fraction passes freezeAt. */
    public static boolean frozen(Object character) {
        float at = freezeAt;
        if (at < 0.0F || !(character instanceof IGrappleable self)) {
            return false;
        }
        IGrappleable holder = self.isGrappling() ? self : (self.isBeingGrappled() ? self.getGrappledBy() : null);
        return holder != null && holder.getSharedGrappleAnimFraction() >= at;
    }

    /** Render-only, so the server keeps the animated pose its hit checks were written against. */
    public static boolean wants(Object character) {
        return enabled && !GameServer.server && character instanceof IsoGameCharacter chr && (chr.isGrappling() || chr.isBeingGrappled());
    }

    public static IsoGameCharacter partnerOf(IsoGameCharacter chr) {
        IGrappleable other = chr.isGrappling() ? chr.getGrapplingTarget() : chr.getGrappledBy();
        if (other instanceof IsoGameCharacter direct) {
            return direct;
        }
        return other != null && other.getAnimatable() instanceof IsoGameCharacter wrapped ? wrapped : null;
    }

    //============================================================//
    // free arm: a fireman carrier acts with the right arm alone
    //============================================================//

    private static final String HOLD_PREFIX = "PLZ";
    private static final boolean[] FREE_ARM = freeArm();

    private static boolean[] freeArm() {
        boolean[] out = new boolean[SkeletonBone.count()];
        for (SkeletonBone bone : SkeletonBone.all()) {
            String n = bone.getName();
            out[bone.index()] = n.equals("Bip01_Prop1") || n.equals("Bip01_R_Clavicle") || n.equals("Bip01_R_UpperArm")
                || n.equals("Bip01_R_Forearm") || n.equals("Bip01_R_Hand") || n.startsWith("Bip01_R_Finger");
        }
        return out;
    }

    public static boolean freeArmOnly(Object character) {
        return character instanceof IsoGameCharacter chr && chr.isGrappling() && "PLZCarry".equals(chr.getSharedGrappleType())
            && "fireman".equals(chr.getVariableString("plzCarryKind"));
    }

    // Turns and one-arm masks leave the other arm alone, so only a clip that drives both is cut down to the free one.
    public static float freeArmWeight(int boneIdx, float weight, boolean subLayer, float heldArmWeight) {
        if (!subLayer || heldArmWeight <= 0.001F) {
            return weight;
        }
        return boneIdx >= 0 && boneIdx < FREE_ARM.length && FREE_ARM[boneIdx] ? weight : 0.0F;
    }

    public static boolean isKeptHold(String type) {
        return "PLZEscort".equals(type) || "PLZCarry".equals(type) || "PLZHoldHands".equals(type);
    }

    /** Vanilla would throw whoever is held out of a window or over a fence; a player in a PLZ hold is not a corpse. */
    public static boolean isPlayerHold(IsoGameCharacter chr) {
        String type = chr.getSharedGrappleType();
        return chr.isGrappling() && type != null && type.startsWith(HOLD_PREFIX);
    }

    //============================================================//
    // skeleton layout
    //============================================================//

    public static final class Rig {
        final Object owner;
        final int count;
        final int[] parent;
        final int[][] arm = new int[2][3];
        final boolean[] armOk = new boolean[2];
        final int[][][] subtree = new int[2][3][];
        final int[][] handGroup = new int[2][];
        final boolean[] inHand;
        final int[] handSide;
        final boolean[] segment;
        final boolean[] helper;
        final int spine;
        final int pelvis;
        final int[] spineSubtree;
        final int spineLow;
        final int[] lowSubtree;
        final int head;
        final int[] headSubtree;
        final String[] names;
        final int[][] leg = new int[2][4];
        final int[][][] legSubtree = new int[2][4][];
        final boolean legsOk;
        final int[] trunk;

        public Rig(Object owner, String[] names, int[] parents) {
            this.owner = owner;
            this.count = names.length;
            this.names = names;
            this.parent = new int[this.count];
            this.inHand = new boolean[this.count];
            this.handSide = new int[this.count];
            java.util.Arrays.fill(this.handSide, -1);
            this.segment = new boolean[this.count];
            for (int i = 0; i < this.count; i++) {
                int p = parents[i];
                this.parent[i] = p >= 0 && p < i ? p : -1;
            }

            for (int side = 0; side < 2; side++) {
                boolean ok = true;
                for (int link = 0; link < 3; link++) {
                    int idx = indexOf(names, ARM[side][link]);
                    this.arm[side][link] = idx;
                    ok &= idx >= 0;
                }
                ok = ok && this.parent[this.arm[side][1]] == this.arm[side][0] && this.parent[this.arm[side][2]] == this.arm[side][1];
                this.armOk[side] = ok;
                if (ok) {
                    for (int link = 0; link < 3; link++) {
                        this.subtree[side][link] = descendants(this.arm[side][link]);
                    }
                    this.handGroup[side] = this.subtree[side][2];
                    for (int idx : this.handGroup[side]) {
                        this.inHand[idx] = true;
                        this.handSide[idx] = side;
                    }
                } else {
                    this.handGroup[side] = new int[0];
                }
            }

            this.helper = new boolean[this.count];
            for (int i = 0; i < this.count; i++) {
                this.helper[i] = isHelper(names[i]);
            }
            for (int i = 0; i < this.count; i++) {
                int p = this.parent[i];
                this.segment[i] = p >= 0 && this.parent[p] >= 0 && !this.helper[i] && !this.helper[p];
            }

            this.spine = indexOf(names, SPINE_PIVOT);
            this.pelvis = indexOf(names, PELVIS);
            this.spineSubtree = this.spine >= 0 ? descendants(this.spine) : new int[0];
            this.spineLow = this.spine >= 0 && this.parent[this.spine] >= 0 && SPINE_LOW.equalsIgnoreCase(names[this.parent[this.spine]])
                ? this.parent[this.spine]
                : -1;
            this.lowSubtree = this.spineLow >= 0 ? torsoOnly(this.spineLow) : new int[0];
            this.head = indexOf(names, HEAD);
            this.headSubtree = this.head >= 0 ? descendants(this.head) : new int[0];

            boolean legs = this.spine >= 0 && this.head >= 0;
            for (int side = 0; side < 2; side++) {
                for (int link = 0; link < 4; link++) {
                    int idx = indexOf(names, LEG[side][link]);
                    this.leg[side][link] = idx;
                    legs &= idx >= 0 && (link == 0 || this.parent[idx] == this.leg[side][link - 1]);
                    this.legSubtree[side][link] = idx >= 0 ? descendants(idx) : new int[0];
                }
            }
            this.legsOk = legs;
            this.trunk = legs ? trunk() : new int[0];
        }

        private int[] trunk() {
            boolean[] cut = new boolean[this.count];
            for (int side = 0; side < 2; side++) {
                for (int idx : this.legSubtree[side][0]) {
                    cut[idx] = true;
                }
            }
            int top = this.spine;
            while (this.parent[top] >= 0 && this.parent[this.parent[top]] >= 0) {
                top = this.parent[top];
            }
            int n = 0;
            int[] tmp = new int[this.count];
            for (int idx : descendants(top)) {
                if (!cut[idx]) {
                    tmp[n++] = idx;
                }
            }
            return java.util.Arrays.copyOf(tmp, n);
        }

        /** The lower spine's subtree without the legs and skirt bones hanging off it (thighs are Spine's children). */
        private int[] torsoOnly(int root) {
            boolean[] cut = new boolean[this.count];
            for (int i = 0; i < this.count; i++) {
                String n = this.names[i] == null ? "" : this.names[i].toLowerCase(Locale.ROOT);
                if (this.parent[i] == root && (n.contains("thigh") || n.contains("dress"))) {
                    for (int d : descendants(i)) {
                        cut[d] = true;
                    }
                }
            }
            int[] all = descendants(root);
            int n = 0;
            int[] tmp = new int[all.length];
            for (int idx : all) {
                if (!cut[idx]) {
                    tmp[n++] = idx;
                }
            }
            int[] out = new int[n];
            System.arraycopy(tmp, 0, out, 0, n);
            return out;
        }

        /** Clothing and attachment bones sit on the skeleton whatever is worn, so they are never a contact. */
        private static boolean isHelper(String name) {
            String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
            return n.isEmpty() || n.contains("prop") || n.contains("translation") || n.contains("dress") || n.contains("backpack")
                || n.contains("dummy") || n.equals("body");
        }

        public boolean isFor(Object owner, int count) {
            return this.owner == owner && this.count == count;
        }

        private int[] descendants(int root) {
            int n = 0;
            int[] tmp = new int[this.count];
            for (int i = 0; i < this.count; i++) {
                int at = i;
                while (at >= 0 && at != root) {
                    at = this.parent[at];
                }
                if (at == root) {
                    tmp[n++] = i;
                }
            }
            int[] out = new int[n];
            System.arraycopy(tmp, 0, out, 0, n);
            return out;
        }

        private static int indexOf(String[] names, String lower) {
            for (int i = 0; i < names.length; i++) {
                if (names[i] != null && names[i].equalsIgnoreCase(lower)) {
                    return i;
                }
            }
            return -1;
        }
    }

    //============================================================//
    // per-character snapshot
    //============================================================//

    public static final class Pose {
        Rig rig;
        float[] vanPos = new float[0];
        float[] vanAxes = new float[0];
        float[] drawnPos = new float[0];
        float[] drawnAxes = new float[0];
        float wx;
        float wy;
        float wz;
        float angle;
        long stampMs;
        final int[] anchorSeg = { -1, -1 };
        final float[][] info = new float[2][INFO_FIELDS];
        final String[] anchorName = new String[2];
        float lift;
        float speed;
        final float[] rawHead = new float[3];
        final float[] rawHeadAxes = new float[9];
        float facesWeight;
        float facesRise;
        float facesDrop;

        public float facesWeight() {
            return this.facesWeight;
        }

        /** How far this character's mouth was raised (positive) or lowered to meet the other's. */
        public float facesMove() {
            return this.facesRise - this.facesDrop;
        }

        public void bind(Rig rig) {
            this.rig = rig;
            int n = rig.count;
            if (this.vanPos.length != n * 3) {
                this.vanPos = new float[n * 3];
                this.vanAxes = new float[n * 9];
                this.drawnPos = new float[n * 3];
                this.drawnAxes = new float[n * 9];
            }
        }

        public void captureVanilla(Matrix4f[] model) {
            copy(model, this.vanPos, this.vanAxes, this.rig.count, true);
        }

        public void captureDrawn(Matrix4f[] model, float x, float y, float z, float renderedAngle, long now) {
            long dt = now - this.stampMs;
            if (this.rig != null && dt > 0L && dt <= STALE_MS) {
                float moved = (float)Math.sqrt((x - this.wx) * (x - this.wx) + (y - this.wy) * (y - this.wy));
                this.speed += (moved * 1000.0F / dt - this.speed) * Math.min(1.0F, (float)dt / SPEED_EASE_MS);
            } else if (dt > STALE_MS) {
                this.speed = 0.0F;
            }
            copy(model, this.drawnPos, this.drawnAxes, this.rig.count, false);
            if (this.rig.head >= 0) {
                System.arraycopy(this.drawnPos, this.rig.head * 3, this.rawHead, 0, 3);
                System.arraycopy(this.drawnAxes, this.rig.head * 9, this.rawHeadAxes, 0, 9);
            }
            this.facesWeight = 0.0F;
            this.facesRise = 0.0F;
            this.facesDrop = 0.0F;
            this.wx = x;
            this.wy = y;
            this.wz = z;
            this.angle = renderedAngle;
            this.cos = (float)Math.cos(renderedAngle);
            this.sin = (float)Math.sin(renderedAngle);
            this.stampMs = now;
        }

        private float[] mapped = new float[0];
        float cos = 1.0F;
        float sin = 0.0F;
        final float[] heldLean = new float[3];
        final float[] leanApplied = new float[3];
        float leanEnvelope;
        boolean leanContact;
        long leanStamp = Long.MIN_VALUE;

        public float leanAngle() {
            return len(this.leanApplied);
        }

        float[] mappedScratch(int bones) {
            if (this.mapped.length < bones * 3) {
                this.mapped = new float[bones * 3];
            }
            return this.mapped;
        }

        public boolean fresh(long now) {
            return this.rig != null && now - this.stampMs <= STALE_MS;
        }

        public float info(int side, int field) {
            return side >= 0 && side < 2 && field >= 0 && field < INFO_FIELDS ? this.info[side][field] : 0.0F;
        }

        public String anchor(int side) {
            return side >= 0 && side < 2 ? this.anchorName[side] : null;
        }

        void clearInfo() {
            for (int side = 0; side < 2; side++) {
                java.util.Arrays.fill(this.info[side], 0.0F);
                this.anchorName[side] = null;
            }
        }

        private static void copy(Matrix4f[] model, float[] pos, float[] axes, int count, boolean normalise) {
            for (int i = 0; i < count; i++) {
                Matrix4f m = model[i];
                pos[i * 3] = m.m03;
                pos[i * 3 + 1] = m.m13;
                pos[i * 3 + 2] = m.m23;
                int a = i * 9;
                axes[a] = m.m00;
                axes[a + 1] = m.m10;
                axes[a + 2] = m.m20;
                axes[a + 3] = m.m01;
                axes[a + 4] = m.m11;
                axes[a + 5] = m.m21;
                axes[a + 6] = m.m02;
                axes[a + 7] = m.m12;
                axes[a + 8] = m.m22;
                if (normalise) {
                    for (int c = 0; c < 3; c++) {
                        int o = a + c * 3;
                        float len = (float)Math.sqrt(axes[o] * axes[o] + axes[o + 1] * axes[o + 1] + axes[o + 2] * axes[o + 2]);
                        if (len > 1.0E-6F) {
                            axes[o] /= len;
                            axes[o + 1] /= len;
                            axes[o + 2] /= len;
                        }
                    }
                }
            }
        }
    }

    //============================================================//
    // model <-> world, the inverse of Model.vectorToWorldCoords
    //============================================================//

    public static void toWorld(Pose pose, float[] v) {
        float x = -v[0];
        float y = v[1];
        float z = v[2];
        float c = pose.cos;
        float s = pose.sin;
        float rx = x * c - z * s;
        float rz = x * s + z * c;
        v[0] = rx * WORLD_XY + pose.wx;
        v[1] = rz * WORLD_XY + pose.wy;
        v[2] = y * WORLD_Z + pose.wz;
    }

    public static void toModel(Pose pose, float[] v) {
        float rx = (v[0] - pose.wx) / WORLD_XY;
        float rz = (v[1] - pose.wy) / WORLD_XY;
        float y = (v[2] - pose.wz) / WORLD_Z;
        float c = pose.cos;
        float s = pose.sin;
        float x = rx * c + rz * s;
        float z = -rx * s + rz * c;
        v[0] = -x;
        v[1] = y;
        v[2] = z;
    }

    static void carry(Pose from, Pose to, float[] v) {
        toWorld(from, v);
        toModel(to, v);
    }

    private static void carry(Pose from, Pose to, float[] v, float dx, float dy) {
        toWorld(from, v);
        v[0] += dx;
        v[1] += dy;
        toModel(to, v);
    }

    //============================================================//
    // the pass
    //============================================================//

    /**
     * Keeps every hand contact the animator authored in the unresized pair. {@code model} is the drawn
     * palette of {@code me}, already resized; only the upper body is rewritten. A held character only
     * reaches back for a hand that is reaching for theirs: a limp or cuffed arm is not a grip.
     */
    public static void apply(Pose me, Pose other, float near, float far, boolean holder, Matrix4f[] model, long nowMs) {
        apply(me, other, near, far, holder, false, 0.0F, model, nowMs);
    }

    /** {@code spacing}: tiles further apart than authored; contacts are read as if the pair stood where the clip put them. */
    public static void apply(Pose me, Pose other, float near, float far, boolean holder, boolean grips, float spacing, Matrix4f[] model, long nowMs) {
        apply(me, other, near, far, holder, grips, spacing, false, model, nowMs);
    }

    /** {@code posedHeld}: the authored pair is the holder unresized and the held character as drawn. */
    public static void apply(Pose me, Pose other, float near, float far, boolean holder, boolean grips, float spacing, boolean posedHeld, Matrix4f[] model, long nowMs) {
        apply(me, other, near, far, holder, grips, spacing, posedHeld, posedHeld, model, nowMs);
    }

    /** {@code rides}: the held character rises with the holder's resized chest once their feet leave the ground. */
    public static void apply(Pose me, Pose other, float near, float far, boolean holder, boolean grips, float spacing, boolean posedHeld,
            boolean rides, Matrix4f[] model, long nowMs) {
        me.clearInfo();
        Rig rig = me.rig;
        Rig otherRig = other.rig;
        if (rig == null || otherRig == null) {
            return;
        }

        float sx = 0.0F;
        float sy = 0.0F;
        float apart = (float)Math.sqrt((other.wx - me.wx) * (other.wx - me.wx) + (other.wy - me.wy) * (other.wy - me.wy));
        if (spacing != 0.0F && apart > 1.0E-4F) {
            sx = (other.wx - me.wx) / apart * spacing;
            sy = (other.wy - me.wy) / apart * spacing;
        }

        float lift = rides && !holder ? carryLift(me, rig, other, otherRig, posedHeld) : 0.0F;
        if (lift != 0.0F) {
            for (int i = 0; i < rig.count; i++) {
                model[i].m13 += lift;
            }
        }
        me.lift = lift;
        me.info[0][INFO_LIFT] = lift;
        me.info[1][INFO_LIFT] = lift;

        float[] myRef = posedHeld && !holder ? me.drawnPos : me.vanPos;
        float[] otherRef = posedHeld && holder ? other.drawnPos : other.vanPos;
        float[] otherRefAxes = posedHeld && holder ? other.drawnAxes : other.vanAxes;
        float[][] goals = new float[2][];
        float[][] contactGoals = new float[2][];
        float contactWeight = 0.0F;
        float[] v = new float[3];
        float[] mapped = me.mappedScratch(otherRig.count);
        for (int i = 0; i < otherRig.count; i++) {
            load(otherRef, i, v);
            carry(other, me, v, -sx, -sy);
            mapped[i * 3] = v[0];
            mapped[i * 3 + 1] = v[1];
            mapped[i * 3 + 2] = v[2];
        }
        float[] a = new float[3];
        float[] b = new float[3];
        for (int side = 0; side < 2; side++) {
            if (!rig.armOk[side]) {
                continue;
            }

            float best = Float.MAX_VALUE;
            int bestSeg = -1;
            float bestT = 0.0F;
            float keptDist = Float.MAX_VALUE;
            float keptT = 0.0F;
            int kept = me.anchorSeg[side];
            for (int h : rig.handGroup[side]) {
                load(myRef, h, v);
                for (int j = 0; j < otherRig.count; j++) {
                    if (!otherRig.segment[j]) {
                        continue;
                    }
                    int pj = otherRig.parent[j];
                    load(mapped, pj, a);
                    load(mapped, j, b);
                    float t = closestT(a, b, v);
                    float d = distTo(a, b, t, v);
                    if (d < best) {
                        best = d;
                        bestSeg = j;
                        bestT = t;
                    }
                    if (j == kept && d < keptDist) {
                        keptDist = d;
                        keptT = t;
                    }
                }
            }
            if (bestSeg < 0) {
                continue;
            }
            if (kept >= 0 && keptDist <= best * ANCHOR_KEEP + ANCHOR_KEEP_ABS) {
                bestSeg = kept;
                bestT = keptT;
                best = keptDist;
            }
            me.anchorSeg[side] = bestSeg;

            float weight = 1.0F - smoothstep(near, far, best);
            float[] info = me.info[side];
            info[INFO_DIST] = best;
            info[INFO_WEIGHT] = weight;
            me.anchorName[side] = otherRig.names[bestSeg];
            if (weight <= 0.0F) {
                me.anchorSeg[side] = -1;
                continue;
            }

            int pj = otherRig.parent[bestSeg];
            int theirSide = otherRig.handSide[bestSeg] >= 0 ? otherRig.handSide[bestSeg] : otherRig.handSide[pj];
            boolean mutual = holdsBack(other, theirSide, rig, side);
            info[INFO_MUTUAL] = mutual ? 1.0F : 0.0F;
            if (!holder && !mutual && !grips) {
                continue;
            }

            int wrist = rig.arm[side][2];
            load(myRef, wrist, v);
            carry(me, other, v, sx, sy);
            lerp(otherRef, pj, bestSeg, bestT, a);
            float dx = v[0] - a[0];
            float dy = v[1] - a[1];
            float dz = v[2] - a[2];
            int ax = pj * 9;
            float lx = dx * otherRefAxes[ax] + dy * otherRefAxes[ax + 1] + dz * otherRefAxes[ax + 2];
            float ly = dx * otherRefAxes[ax + 3] + dy * otherRefAxes[ax + 4] + dz * otherRefAxes[ax + 5];
            float lz = dx * otherRefAxes[ax + 6] + dy * otherRefAxes[ax + 7] + dz * otherRefAxes[ax + 8];

            lerp(other.drawnPos, pj, bestSeg, bestT, a);
            float[] da = other.drawnAxes;
            a[0] += lx * da[ax] + ly * da[ax + 3] + lz * da[ax + 6];
            a[1] += lx * da[ax + 1] + ly * da[ax + 4] + lz * da[ax + 7];
            a[2] += lx * da[ax + 2] + ly * da[ax + 5] + lz * da[ax + 8];
            a[1] += holder ? other.lift : 0.0F;
            carry(other, me, a);

            float share = mutual ? mutualShare(me, other, rig, side, otherRig, theirSide, b) : 1.0F;
            Matrix4f w = model[wrist];
            float cx = w.m03 + (a[0] - w.m03) * share;
            float cy = w.m13 + (a[1] - w.m13) * share;
            float cz = w.m23 + (a[2] - w.m23) * share;
            float gx = w.m03 + (cx - w.m03) * weight;
            float gy = w.m13 + (cy - w.m13) * weight;
            float gz = w.m23 + (cz - w.m23) * weight;
            info[INFO_MOVE] = (float)Math.sqrt((gx - w.m03) * (gx - w.m03) + (gy - w.m13) * (gy - w.m13) + (gz - w.m23) * (gz - w.m23));
            goals[side] = new float[] { gx, gy, gz };
            contactGoals[side] = new float[] { cx, cy, cz };
            contactWeight = Math.max(contactWeight, weight);
        }

        steadyLean(me, leanNeeded(model, rig, contactGoals), contactWeight, nowMs, me.speed < STILL_SPEED);
        applyLean(model, rig, me.leanApplied);
        float lean = me.leanAngle();
        for (int side = 0; side < 2; side++) {
            float[] goal = goals[side];
            if (goal != null) {
                me.info[side][INFO_LEAN] = lean;
                me.info[side][INFO_CLAMPED] = solveArm(model, rig, side, goal[0], goal[1], goal[2]) ? 1.0F : 0.0F;
            }
        }
    }

    //============================================================//
    // meeting faces
    //============================================================//

    /**
     * Brings the two mouths together the way the clip did on two default bodies. Follows how close the clip
     * holds the heads, so it eases in with the lean. Feet stay planted and joined hands stay joined, so a
     * node using it needs no {@link #apply}.
     */
    public static void meetFaces(Pose me, Pose other, float spacing, float fraction, Matrix4f[] model) {
        Rig rig = me.rig;
        Rig otherRig = other.rig;
        me.clearInfo();
        if (rig == null || otherRig == null || !rig.legsOk || otherRig.head < 0) {
            return;
        }

        float wdx = other.wx - me.wx;
        float wdy = other.wy - me.wy;
        float apart = (float)Math.sqrt(wdx * wdx + wdy * wdy);
        if (apart < 1.0E-4F) {
            return;
        }
        float sx = wdx / apart * spacing;
        float sy = wdy / apart * spacing;

        float[] toward = { other.wx, other.wy, me.wz };
        toModel(me, toward);
        toward[1] = 0.0F;
        scaleTo(toward, 1.0F);
        float[] back = { me.wx, me.wy, other.wz };
        toModel(other, back);
        back[1] = 0.0F;
        scaleTo(back, 1.0F);

        float[] myVan = new float[3];
        float[] otherVan = new float[3];
        load(me.vanPos, rig.head, myVan);
        load(other.vanPos, otherRig.head, otherVan);
        carry(other, me, otherVan, -sx, -sy);
        float weight = (1.0F - smoothstep(FACES_NEAR, FACES_FAR, dist(myVan, otherVan)))
            * (1.0F - smoothstep(PART_FROM, PART_TO, fraction));
        if (weight > 0.0F) {
            level(me, other, toward, back, sx, sy, weight, model);
            Pose.copy(model, me.drawnPos, me.drawnAxes, rig.count, false);
        }
        joinHands(me, other, sx, sy, model);
    }

    /** Both hands of a joined pair go to the middle, keeping the gap between the wrists the clip gave them. */
    private static void joinHands(Pose me, Pose other, float sx, float sy, Matrix4f[] model) {
        float[] mine = new float[3];
        float[] theirs = new float[3];
        for (int side = 0; side < 2; side++) {
            if (!me.rig.armOk[side]) {
                continue;
            }
            int wrist = me.rig.arm[side][2];
            load(me.vanPos, wrist, mine);
            float best = Float.MAX_VALUE;
            int bestWrist = -1;
            float[] gap = new float[3];
            for (int s = 0; s < 2; s++) {
                if (!other.rig.armOk[s]) {
                    continue;
                }
                load(other.vanPos, other.rig.arm[s][2], theirs);
                carry(other, me, theirs, -sx, -sy);
                float d = dist(mine, theirs);
                if (d < best) {
                    best = d;
                    bestWrist = other.rig.arm[s][2];
                    for (int c = 0; c < 3; c++) {
                        gap[c] = theirs[c] - mine[c];
                    }
                }
            }
            float weight = 1.0F - smoothstep(JOINED_NEAR, JOINED_FAR, best);
            if (bestWrist < 0 || weight <= 0.0F) {
                continue;
            }
            load(other.drawnPos, bestWrist, theirs);
            carry(other, me, theirs);
            float[] now = pos(model, wrist);
            float[] goal = new float[3];
            for (int c = 0; c < 3; c++) {
                goal[c] = now[c] + ((now[c] + theirs[c] - gap[c]) * 0.5F - now[c]) * weight;
            }
            float[] info = me.info[side];
            info[INFO_WEIGHT] = weight;
            info[INFO_DIST] = best;
            info[INFO_MUTUAL] = 1.0F;
            info[INFO_MOVE] = dist(now, goal);
            me.anchorName[side] = other.rig.names[bestWrist];
            info[INFO_CLAMPED] = solveArm(model, me.rig, side, goal[0], goal[1], goal[2]) ? 1.0F : 0.0F;
        }
    }

    private static void level(Pose me, Pose other, float[] toward, float[] back, float sx, float sy, float weight, Matrix4f[] model) {
        Rig rig = me.rig;
        Rig otherRig = other.rig;
        float[] myMouthVan = mouth(me.vanPos, rig.head * 3, me.vanAxes, rig.head * 9, toward);
        float[] otherMouthVan = mouth(other.vanPos, otherRig.head * 3, other.vanAxes, otherRig.head * 9, back);
        carry(other, me, otherMouthVan, -sx, -sy);
        float[] mine = mouth(me.rawHead, 0, me.rawHeadAxes, 0, toward);
        float[] theirs = mouth(other.rawHead, 0, other.rawHeadAxes, 0, back);
        float mySize = me.rawHead[1] / Math.max(0.1F, me.vanPos[rig.head * 3 + 1]);
        float theirSize = other.rawHead[1] / Math.max(0.1F, other.vanPos[otherRig.head * 3 + 1]);
        carry(other, me, theirs);

        float taller = (mine[1] - theirs[1]) - (myMouthVan[1] - otherMouthVan[1]);
        float shortSize = taller > 0.0F ? theirSize : mySize;
        float gap = Math.abs(taller);
        float rise = Math.min(gap * RISE_SHARE, (TIPTOE_MAX + CHIN_RISE) * shortSize);
        float mid = (along(mine, toward) + along(theirs, toward)) * 0.5F;
        float target = mid - (along(otherMouthVan, toward) - along(myMouthVan, toward)) * 0.5F;
        float forward = along(mine, toward) + (target - along(mine, toward)) * weight;

        me.facesWeight = weight;
        if (taller > 0.0F) {
            me.facesDrop = bendDown(model, rig, mine, toward, (gap - rise) * weight, forward, mySize);
        } else {
            me.facesRise = reachUp(model, rig, mine, toward, rise * weight, forward, mySize);
        }
    }

    private static float along(float[] p, float[] dir) {
        return p[0] * dir[0] + p[2] * dir[2];
    }

    /** The mouth of a head bone: X runs up through the crown and Z out through the face, either way round. */
    private static float[] mouth(float[] pos, int at, float[] axes, int ax, float[] facing) {
        float sign = axes[ax + 6] * facing[0] + axes[ax + 8] * facing[2] < 0.0F ? -1.0F : 1.0F;
        float[] out = new float[3];
        for (int c = 0; c < 3; c++) {
            out[c] = pos[at + c] + axes[ax + c] * MOUTH_UP + axes[ax + 6 + c] * MOUTH_FRONT * sign;
        }
        return out;
    }

    private static float bendDown(Matrix4f[] model, Rig rig, float[] mouth, float[] toward, float drop, float forward, float size) {
        float[] side = sideAxis(toward);
        float[] hip = hipCentre(model, rig);
        float[] spine = pos(model, rig.spine);
        float[] head = pos(model, rig.head);
        float knees = Math.max(0.0F, Math.min((drop - KNEE_FROM * size) * KNEE_SHARE, KNEE_MAX * size));
        float most = Math.max(knees, KNEE_MAX * size);
        float least = forward - HIPS_FRONT_MAX * size;
        float bow = bowFor(mouth, hip, spine, head, side, toward, drop - knees, least);
        // A deeper bow throws the mouth forward; past this the knees bend instead, or the weight sits behind the heels.
        if (forward - along(bowed(mouth, hip, spine, head, side, bow), toward) < -HIPS_BACK_MAX * size) {
            float lo = knees;
            float hi = most;
            for (int i = 0; i < 12; i++) {
                knees = (lo + hi) * 0.5F;
                bow = bowFor(mouth, hip, spine, head, side, toward, drop - knees, least);
                if (forward - along(bowed(mouth, hip, spine, head, side, bow), toward) < -HIPS_BACK_MAX * size) {
                    lo = knees;
                } else {
                    hi = knees;
                }
            }
        }
        float shift = 0.0F;
        float[] bent = mouth;
        // Hips going back use up leg length, so the knees and the bow settle together.
        for (int pass = 0; pass < 6; pass++) {
            bow = bowFor(mouth, hip, spine, head, side, toward, drop - knees, least);
            bent = bowed(mouth, hip, spine, head, side, bow);
            shift = Math.max(-HIPS_BACK_LIMIT * size, Math.min(HIPS_FRONT_MAX * size, forward - along(bent, toward)));
            knees = Math.max(knees, legDrop(model, rig, toward, shift));
        }

        bow(model, rig, side, hip, bow);
        float[] ankles = anklesOf(model, rig);
        moveHips(model, rig, toward, shift, -knees);
        plant(model, rig, toward, ankles);
        return mouth[1] - bent[1] + knees;
    }

    private static void bow(Matrix4f[] model, Rig rig, float[] side, float[] hip, float bow) {
        rotate(model, rig.trunk, hip, axisAngle(side, bow * BOW_HIPS));
        rotate(model, rig.spineSubtree, pos(model, rig.spine), axisAngle(side, bow * (1.0F - BOW_HIPS)));
        rotate(model, rig.headSubtree, pos(model, rig.head), axisAngle(side, -bow * BOW_HEAD_COUNTER));
        for (int arm = 0; arm < 2; arm++) {
            if (rig.arm[arm][0] >= 0) {
                rotate(model, rig.subtree[arm][0], pos(model, rig.arm[arm][0]), axisAngle(side, -bow * BOW_ARMS_HANG));
            }
        }
    }

    private static float bowFor(float[] mouth, float[] hip, float[] spine, float[] head, float[] side, float[] toward, float drop, float reach) {
        float lo = 0.0F;
        float hi = BOW_MAX;
        for (int i = 0; i < 14; i++) {
            float at = (lo + hi) * 0.5F;
            if (mouth[1] - bowed(mouth, hip, spine, head, side, at)[1] < drop) {
                lo = at;
            } else {
                hi = at;
            }
        }
        return Math.max(hi, bowToReach(mouth, hip, spine, head, side, toward, reach));
    }

    /** The smallest bow that carries the mouth {@code reach} far: broad bodies stand further apart than the clip. */
    private static float bowToReach(float[] mouth, float[] hip, float[] spine, float[] head, float[] side, float[] toward, float reach) {
        if (along(mouth, toward) >= reach) {
            return 0.0F;
        }
        float lo = 0.0F;
        float hi = BOW_MAX;
        for (int i = 0; i < 14; i++) {
            float at = (lo + hi) * 0.5F;
            if (along(bowed(mouth, hip, spine, head, side, at), toward) < reach) {
                lo = at;
            } else {
                hi = at;
            }
        }
        return hi;
    }

    private static float[] bowed(float[] mouth, float[] hip, float[] spine, float[] head, float[] side, float bow) {
        float[] r = axisAngle(side, bow * BOW_HIPS);
        float[] m = turned(mouth, hip, r);
        float[] s = turned(spine, hip, r);
        float[] h = turned(head, hip, r);
        r = axisAngle(side, bow * (1.0F - BOW_HIPS));
        m = turned(m, s, r);
        h = turned(h, s, r);
        return turned(m, h, axisAngle(side, -bow * BOW_HEAD_COUNTER));
    }

    /** The shoes are one stiff piece, so a raised heel turns about their tip, ahead of the ball bone. */
    private static float[] shoeTip(float[] ankle, float[] ball) {
        float dx = ball[0] - ankle[0];
        float dz = ball[2] - ankle[2];
        float flat = (float)Math.sqrt(dx * dx + dz * dz);
        float ahead = flat < 1.0E-5F ? 0.0F : SHOE_TIP * dist(ankle, ball) / flat;
        return new float[] { ball[0] + dx * ahead, ball[1], ball[2] + dz * ahead };
    }

    private static float reachUp(Matrix4f[] model, Rig rig, float[] mouth, float[] toward, float rise, float forward, float size) {
        float[] side = sideAxis(toward);
        float[] hip = hipCentre(model, rig);
        float lean = bowToReach(mouth, hip, pos(model, rig.spine), pos(model, rig.head), side, toward, forward - HIPS_FRONT_MAX * size);
        if (lean > 0.0F) {
            float[] leant = bowed(mouth, hip, pos(model, rig.spine), pos(model, rig.head), side, lean);
            bow(model, rig, side, hip, lean);
            mouth = leant;
        }
        float chin = CHIN_MAX * Math.min(1.0F, rise / ((TIPTOE_MAX + CHIN_RISE) * size));
        float[] head = pos(model, rig.head);
        float[] tipped = turned(mouth, head, axisAngle(side, -chin));
        rotate(model, rig.headSubtree, head, axisAngle(side, -chin));

        float heels = Math.max(0.0F, Math.min(TIPTOE_MAX * size, rise - (tipped[1] - mouth[1])));
        float[] ankles = anklesOf(model, rig);
        for (int leg = 0; leg < 2; leg++) {
            float[] ankle = { ankles[leg * 3], ankles[leg * 3 + 1], ankles[leg * 3 + 2] };
            float[] tip = shoeTip(ankle, pos(model, rig.leg[leg][3]));
            float lo = 0.0F;
            float hi = 0.7F;
            for (int i = 0; i < 12; i++) {
                float at = (lo + hi) * 0.5F;
                if (turned(ankle, tip, axisAngle(side, at))[1] - ankle[1] < heels) {
                    lo = at;
                } else {
                    hi = at;
                }
            }
            float[] r = axisAngle(side, hi);
            float[] up = turned(ankle, tip, r);
            System.arraycopy(up, 0, ankles, leg * 3, 3);
            // Turned in place: the ankle itself moves with the shin, or the shin would change length.
            rotate(model, rig.legSubtree[leg][2], ankle, r);
            rotate(model, rig.legSubtree[leg][3], pos(model, rig.leg[leg][3]), transpose(r));
        }

        float shift = Math.max(-HIPS_FRONT_MAX * size, Math.min(HIPS_FRONT_MAX * size, forward - along(tipped, toward)));
        moveHips(model, rig, toward, shift, heels);
        plant(model, rig, toward, ankles);
        return tipped[1] - mouth[1] + heels;
    }

    /** Turning about it by a positive angle bows the upper body {@code toward} the partner. */
    private static float[] sideAxis(float[] toward) {
        return new float[] { toward[2], 0.0F, -toward[0] };
    }

    private static float[] turned(float[] p, float[] pivot, float[] r) {
        float x = p[0] - pivot[0];
        float y = p[1] - pivot[1];
        float z = p[2] - pivot[2];
        return new float[] {
            pivot[0] + r[0] * x + r[1] * y + r[2] * z,
            pivot[1] + r[3] * x + r[4] * y + r[5] * z,
            pivot[2] + r[6] * x + r[7] * y + r[8] * z,
        };
    }

    private static float[] hipCentre(Matrix4f[] model, Rig rig) {
        float[] l = pos(model, rig.leg[0][0]);
        float[] r = pos(model, rig.leg[1][0]);
        return new float[] { (l[0] + r[0]) * 0.5F, (l[1] + r[1]) * 0.5F, (l[2] + r[2]) * 0.5F };
    }

    private static float[] anklesOf(Matrix4f[] model, Rig rig) {
        float[] out = new float[6];
        for (int leg = 0; leg < 2; leg++) {
            System.arraycopy(pos(model, rig.leg[leg][2]), 0, out, leg * 3, 3);
        }
        return out;
    }

    /** How far the hips must come down for both feet to reach the floor once they shift. */
    private static float legDrop(Matrix4f[] model, Rig rig, float[] toward, float shift) {
        float most = 0.0F;
        for (int leg = 0; leg < 2; leg++) {
            float[] t = pos(model, rig.leg[leg][0]);
            float[] c = pos(model, rig.leg[leg][1]);
            float[] f = pos(model, rig.leg[leg][2]);
            float reach = (dist(t, c) + dist(c, f)) * LEG_REACH;
            float x = t[0] + toward[0] * shift - f[0];
            float z = t[2] + toward[2] * shift - f[2];
            float tall = (float)Math.sqrt(Math.max(0.0F, reach * reach - x * x - z * z));
            most = Math.max(most, t[1] - f[1] - tall);
        }
        return most;
    }

    private static void moveHips(Matrix4f[] model, Rig rig, float[] toward, float shift, float up) {
        for (int idx : rig.trunk) {
            move(model[idx], toward, shift, up);
        }
        for (int leg = 0; leg < 2; leg++) {
            for (int idx : rig.legSubtree[leg][0]) {
                move(model[idx], toward, shift, up);
            }
        }
    }

    private static void move(Matrix4f m, float[] toward, float shift, float up) {
        m.m03 += toward[0] * shift;
        m.m13 += up;
        m.m23 += toward[2] * shift;
    }

    private static void plant(Matrix4f[] model, Rig rig, float[] toward, float[] ankles) {
        for (int leg = 0; leg < 2; leg++) {
            solveLimb(model, rig.leg[leg], rig.legSubtree[leg], ankles[leg * 3], ankles[leg * 3 + 1], ankles[leg * 3 + 2], toward);
        }
    }

    private static void scaleTo(float[] v, float length) {
        float l = len(v);
        if (l > 1.0E-6F) {
            v[0] *= length / l;
            v[1] *= length / l;
            v[2] *= length / l;
        }
    }

    /** How far a carried partner rides to stay on the holder's chest once either is resized; nothing while their feet are down. */
    static float carryLift(Pose me, Rig rig, Pose holder, Rig holderRig, boolean posedHeld) {
        if (holderRig.spine < 0) {
            return 0.0F;
        }
        float[] authored = posedHeld ? me.drawnPos : me.vanPos;
        float lowest = Float.MAX_VALUE;
        for (int i = 0; i < rig.count; i++) {
            if (rig.segment[i]) {
                lowest = Math.min(lowest, authored[i * 3 + 1]);
            }
        }
        if (lowest == Float.MAX_VALUE) {
            return 0.0F;
        }
        int at = holderRig.spine * 3 + 1;
        float rise = holder.drawnPos[at] - holder.vanPos[at];
        if (posedHeld) {
            return rise * smoothstep(LIFT_FROM, LIFT_TO, lowest);
        }
        float sunk = rig.pelvis >= 0 ? me.vanPos[rig.pelvis * 3 + 1] - me.drawnPos[rig.pelvis * 3 + 1] : 0.0F;
        return (rise + sunk) * smoothstep(CARRY_FROM, CARRY_TO, lowest);
    }

    /**
     * How much of a hand-to-hand meeting this side covers. Raising an arm has room to spare and reaching down
     * runs out, so the lower shoulder travels further; the partner computes the complement from the same poses.
     */
    private static float mutualShare(Pose me, Pose other, Rig rig, int side, Rig otherRig, int theirSide, float[] scratch) {
        if (theirSide < 0 || !otherRig.armOk[theirSide]) {
            return MUTUAL_SHARE;
        }
        load(other.drawnPos, otherRig.arm[theirSide][0], scratch);
        carry(other, me, scratch);
        float mine = me.drawnPos[rig.arm[side][0] * 3 + 1];
        float share = MUTUAL_SHARE - (mine - scratch[1]) * SHARE_GAIN;
        return Math.max(SHARE_MIN, Math.min(1.0F - SHARE_MIN, share));
    }

    /**
     * Holds the lean still for the whole contact instead of letting it ride the arm: eases in once hands meet,
     * keeps the deepest lean asked for, eases out as they part. A pause longer than LEAN_RESET_MS starts afresh.
     */
    public static void steadyLean(Pose p, float[] need, float contactWeight, long nowMs) {
        steadyLean(p, need, contactWeight, nowMs, false);
    }

    /** {@code relax}: standing still, a lean no longer asked for eases back down instead of being held for the whole contact. */
    public static void steadyLean(Pose p, float[] need, float contactWeight, long nowMs, boolean relax) {
        long dt = p.leanStamp == Long.MIN_VALUE ? LEAN_RESET_MS + 1L : nowMs - p.leanStamp;
        if (dt > LEAN_RESET_MS || dt < 0L) {
            java.util.Arrays.fill(p.heldLean, 0.0F);
            p.leanEnvelope = 0.0F;
            p.leanContact = false;
            dt = 0L;
        }
        p.leanStamp = nowMs;

        boolean contact = contactWeight > (p.leanContact ? CONTACT_OFF : CONTACT_ON);
        p.leanContact = contact;
        float step = (float)dt / (float)LEAN_EASE_MS;
        p.leanEnvelope = Math.max(0.0F, Math.min(1.0F, p.leanEnvelope + (contact ? step : -step)));
        if (contact && len(need) > len(p.heldLean)) {
            System.arraycopy(need, 0, p.heldLean, 0, 3);
        } else if (contact && relax) {
            float k = Math.min(1.0F, (float)dt / LEAN_RELAX_MS);
            for (int c = 0; c < 3; c++) {
                p.heldLean[c] += (need[c] - p.heldLean[c]) * k;
            }
        } else if (!contact && p.leanEnvelope <= 0.0F) {
            java.util.Arrays.fill(p.heldLean, 0.0F);
        }

        float e = p.leanEnvelope * p.leanEnvelope * (3.0F - 2.0F * p.leanEnvelope);
        for (int c = 0; c < 3; c++) {
            p.leanApplied[c] = p.heldLean[c] * e;
        }
    }

    /** Instant lean for {@code goals}: applies it and returns its angle. */
    public static float lean(Matrix4f[] model, Rig rig, float[][] goals) {
        float[] need = leanNeeded(model, rig, goals);
        applyLean(model, rig, need);
        return Math.min(len(need), MAX_LEAN);
    }

    /** Splits a lean between the lower and upper spine so it curves, and lets the head keep most of its line. */
    public static void applyLean(Matrix4f[] model, Rig rig, float[] rotation) {
        float angle = len(rotation);
        if (angle < 1.0E-6F || rig.spine < 0) {
            return;
        }
        float[] axis = { rotation[0] / angle, rotation[1] / angle, rotation[2] / angle };
        angle = Math.min(angle, MAX_LEAN);
        float low = rig.spineLow >= 0 ? angle * LOW_SHARE : 0.0F;
        if (low > 0.0F) {
            rotate(model, rig.lowSubtree, pos(model, rig.spineLow), axisAngle(axis, low));
        }
        rotate(model, rig.spineSubtree, pos(model, rig.spine), axisAngle(axis, angle - low));
        if (rig.head >= 0) {
            rotate(model, rig.headSubtree, pos(model, rig.head), axisAngle(axis, -angle * HEAD_COUNTER));
        }
    }

    /** Whether the partner's hand {@code theirSide} held {@code mySide}'s hand on the last pass; their anchors are segments of {@code mine}. */
    private static boolean holdsBack(Pose other, int theirSide, Rig mine, int mySide) {
        if (theirSide < 0) {
            return false;
        }
        int seg = other.anchorSeg[theirSide];
        if (seg < 0 || seg >= mine.count) {
            return false;
        }
        int parent = mine.parent[seg];
        return mine.handSide[seg] == mySide || (parent >= 0 && mine.handSide[parent] == mySide);
    }

    /**
     * The lean, as a rotation vector, that lets the arms reach {@code goals}; applies nothing. Each short arm
     * asks for its own lean and the asks are blended by how short each falls, so it never snaps between arms.
     */
    public static float[] leanNeeded(Matrix4f[] model, Rig rig, float[][] goals) {
        float[] none = new float[3];
        if (rig.spine < 0) {
            return none;
        }

        float[] pivot = pos(model, rig.spine);
        float rx = 0.0F;
        float ry = 0.0F;
        float rz = 0.0F;
        float total = 0.0F;
        for (int side = 0; side < 2; side++) {
            float[] goal = goals[side];
            if (goal == null) {
                continue;
            }
            float[] pu = pos(model, rig.arm[side][0]);
            float[] pf = pos(model, rig.arm[side][1]);
            float[] ph = pos(model, rig.arm[side][2]);
            float reach = (dist(pu, pf) + dist(pf, ph)) * LEAN_REACH;
            float shortBy = dist(pu, goal) - reach;
            if (shortBy <= 0.0F) {
                continue;
            }

            float[] vv = { pu[0] - pivot[0], pu[1] - pivot[1], pu[2] - pivot[2] };
            float[] ww = { goal[0] - pivot[0], goal[1] - pivot[1], goal[2] - pivot[2] };
            float[] axis = cross(vv, ww);
            float axisLen = len(axis);
            if (axisLen < 1.0E-6F) {
                continue;
            }
            axis[0] /= axisLen;
            axis[1] /= axisLen;
            axis[2] /= axisLen;

            float angle = leanFor(axis, (float)Math.atan2(axisLen, dot(vv, ww)), vv, pivot, goal, reach);
            rx += axis[0] * angle * shortBy;
            ry += axis[1] * angle * shortBy;
            rz += axis[2] * angle * shortBy;
            total += shortBy;
        }
        if (total <= 0.0F) {
            return none;
        }
        return new float[] { rx / total, ry / total, rz / total };
    }

    private static float leanFor(float[] axis, float span, float[] v, float[] pivot, float[] goal, float reach) {
        float hi = Math.min(MAX_LEAN, span);
        if (shortAfter(axis, hi, v, pivot, goal, reach) > 0.0F) {
            return hi;
        }
        float lo = 0.0F;
        for (int i = 0; i < 14; i++) {
            float mid = (lo + hi) * 0.5F;
            if (shortAfter(axis, mid, v, pivot, goal, reach) > 0.0F) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return hi;
    }

    private static float shortAfter(float[] axis, float angle, float[] v, float[] pivot, float[] goal, float reach) {
        float[] r = axisAngle(axis, angle);
        float sx = pivot[0] + r[0] * v[0] + r[1] * v[1] + r[2] * v[2];
        float sy = pivot[1] + r[3] * v[0] + r[4] * v[1] + r[5] * v[2];
        float sz = pivot[2] + r[6] * v[0] + r[7] * v[1] + r[8] * v[2];
        return dist(new float[] { sx, sy, sz }, goal) - reach;
    }

    private static float[] pos(Matrix4f[] model, int bone) {
        Matrix4f m = model[bone];
        return new float[] { m.m03, m.m13, m.m23 };
    }

    /** Returns true when the goal was out of reach and the arm stopped short. */
    public static boolean solveArm(Matrix4f[] model, Rig rig, int side, float gx, float gy, float gz) {
        return solveLimb(model, rig.arm[side], rig.subtree[side], gx, gy, gz, null);
    }

    /** {@code bend}: which way the middle joint goes when the limb is straight; null for any. */
    private static boolean solveLimb(Matrix4f[] model, int[] limb, int[][] subtree, float gx, float gy, float gz, float[] bend) {
        int u = limb[0];
        int f = limb[1];
        int h = limb[2];
        Matrix4f mu = model[u];
        Matrix4f mf = model[f];
        Matrix4f mh = model[h];
        float[] pu = { mu.m03, mu.m13, mu.m23 };
        float[] pf = { mf.m03, mf.m13, mf.m23 };
        float[] ph = { mh.m03, mh.m13, mh.m23 };

        float la = dist(pu, pf);
        float lb = dist(pf, ph);
        float[] to = { gx - pu[0], gy - pu[1], gz - pu[2] };
        float reach = len(to);
        if (la < 1.0E-5F || lb < 1.0E-5F || reach < 1.0E-5F) {
            return false;
        }
        float[] dir = { to[0] / reach, to[1] / reach, to[2] / reach };
        float min = Math.abs(la - lb) * 1.001F + 1.0E-5F;
        float max = (la + lb) * 0.999F;
        boolean clamped = reach > max || reach < min;
        reach = Math.max(min, Math.min(max, reach));

        float[] elbow = { pf[0] - pu[0], pf[1] - pu[1], pf[2] - pu[2] };
        float[] knee = elbow;
        if (bend != null) {
            // Read against the leg's own old line: hips that slid back would otherwise point the knee backwards.
            knee = turned(elbow, new float[3], between(new float[] { ph[0] - pu[0], ph[1] - pu[1], ph[2] - pu[2] }, dir));
        }
        float along = dot(knee, dir);
        float[] pole = { knee[0] - dir[0] * along, knee[1] - dir[1] * along, knee[2] - dir[2] * along };
        if (bend != null) {
            // A nearly straight leg has a knee direction made of noise, so lean on the way it should fold.
            float off = dot(bend, dir);
            for (int c = 0; c < 3; c++) {
                pole[c] += (bend[c] - dir[c] * off) * la * 0.2F;
            }
        }
        float poleLen = len(pole);
        if (poleLen < 1.0E-6F) {
            pole = perpendicular(dir);
        } else {
            pole[0] /= poleLen;
            pole[1] /= poleLen;
            pole[2] /= poleLen;
        }

        float cosA = (la * la + reach * reach - lb * lb) / (2.0F * la * reach);
        cosA = Math.max(-1.0F, Math.min(1.0F, cosA));
        float sinA = (float)Math.sqrt(1.0F - cosA * cosA);
        float[] newElbow = {
            pu[0] + dir[0] * la * cosA + pole[0] * la * sinA,
            pu[1] + dir[1] * la * cosA + pole[1] * la * sinA,
            pu[2] + dir[2] * la * cosA + pole[2] * la * sinA,
        };

        float[] r1 = between(elbow, new float[] { newElbow[0] - pu[0], newElbow[1] - pu[1], newElbow[2] - pu[2] });
        rotate(model, subtree[0], pu, r1);

        float[] handNow = { mh.m03 - newElbow[0], mh.m13 - newElbow[1], mh.m23 - newElbow[2] };
        float[] goal = { pu[0] + dir[0] * reach - newElbow[0], pu[1] + dir[1] * reach - newElbow[1], pu[2] + dir[2] * reach - newElbow[2] };
        float[] r2 = between(handNow, goal);
        rotate(model, subtree[1], newElbow, r2);

        float[] undo = transpose(mul(r2, r1));
        rotate(model, subtree[2], new float[] { mh.m03, mh.m13, mh.m23 }, undo);
        return clamped;
    }

    //============================================================//
    // maths
    //============================================================//

    private static void load(float[] pos, int bone, float[] out) {
        out[0] = pos[bone * 3];
        out[1] = pos[bone * 3 + 1];
        out[2] = pos[bone * 3 + 2];
    }

    private static void lerp(float[] pos, int from, int to, float t, float[] out) {
        for (int c = 0; c < 3; c++) {
            out[c] = pos[from * 3 + c] + (pos[to * 3 + c] - pos[from * 3 + c]) * t;
        }
    }

    static float closestT(float[] a, float[] b, float[] p) {
        float ex = b[0] - a[0];
        float ey = b[1] - a[1];
        float ez = b[2] - a[2];
        float ll = ex * ex + ey * ey + ez * ez;
        if (ll < 1.0E-10F) {
            return 0.0F;
        }
        float t = ((p[0] - a[0]) * ex + (p[1] - a[1]) * ey + (p[2] - a[2]) * ez) / ll;
        return Math.max(0.0F, Math.min(1.0F, t));
    }

    private static float distTo(float[] a, float[] b, float t, float[] p) {
        float x = a[0] + (b[0] - a[0]) * t - p[0];
        float y = a[1] + (b[1] - a[1]) * t - p[1];
        float z = a[2] + (b[2] - a[2]) * t - p[2];
        return (float)Math.sqrt(x * x + y * y + z * z);
    }

    static float smoothstep(float e0, float e1, float x) {
        float t = Math.max(0.0F, Math.min(1.0F, (x - e0) / (e1 - e0)));
        return t * t * (3.0F - 2.0F * t);
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static float len(float[] a) {
        return (float)Math.sqrt(dot(a, a));
    }

    private static float dist(float[] a, float[] b) {
        float x = a[0] - b[0];
        float y = a[1] - b[1];
        float z = a[2] - b[2];
        return (float)Math.sqrt(x * x + y * y + z * z);
    }

    private static float[] perpendicular(float[] d) {
        float[] seed = Math.abs(d[1]) < 0.9F ? new float[] { 0.0F, 1.0F, 0.0F } : new float[] { 1.0F, 0.0F, 0.0F };
        float[] c = cross(d, seed);
        float l = len(c);
        return new float[] { c[0] / l, c[1] / l, c[2] / l };
    }

    private static float[] cross(float[] a, float[] b) {
        return new float[] { a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0] };
    }

    /** Row-major 3x3 turning direction {@code from} onto {@code to} by the shortest arc. */
    static float[] between(float[] from, float[] to) {
        float lf = len(from);
        float lt = len(to);
        if (lf < 1.0E-8F || lt < 1.0E-8F) {
            return identity();
        }
        float[] f = { from[0] / lf, from[1] / lf, from[2] / lf };
        float[] t = { to[0] / lt, to[1] / lt, to[2] / lt };
        float[] axis = cross(f, t);
        float s = len(axis);
        float c = dot(f, t);
        if (s < 1.0E-7F) {
            if (c > 0.0F) {
                return identity();
            }
            axis = perpendicular(f);
            s = 0.0F;
            c = -1.0F;
        } else {
            axis[0] /= s;
            axis[1] /= s;
            axis[2] /= s;
        }
        return rodrigues(axis, c, s);
    }

    static float[] axisAngle(float[] axis, float angle) {
        return rodrigues(axis, (float)Math.cos(angle), (float)Math.sin(angle));
    }

    private static float[] rodrigues(float[] axis, float c, float s) {
        float x = axis[0];
        float y = axis[1];
        float z = axis[2];
        float k = 1.0F - c;
        return new float[] {
            c + x * x * k, x * y * k - z * s, x * z * k + y * s,
            y * x * k + z * s, c + y * y * k, y * z * k - x * s,
            z * x * k - y * s, z * y * k + x * s, c + z * z * k,
        };
    }

    private static float[] identity() {
        return new float[] { 1, 0, 0, 0, 1, 0, 0, 0, 1 };
    }

    private static float[] mul(float[] a, float[] b) {
        float[] o = new float[9];
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                o[r * 3 + c] = a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c];
            }
        }
        return o;
    }

    private static float[] transpose(float[] a) {
        return new float[] { a[0], a[3], a[6], a[1], a[4], a[7], a[2], a[5], a[8] };
    }

    /** Rigidly turns every bone in {@code bones} about {@code pivot}; each bone keeps its own scale. */
    static void rotate(Matrix4f[] model, int[] bones, float[] pivot, float[] r) {
        for (int idx : bones) {
            Matrix4f m = model[idx];
            float px = m.m03 - pivot[0];
            float py = m.m13 - pivot[1];
            float pz = m.m23 - pivot[2];
            m.m03 = pivot[0] + r[0] * px + r[1] * py + r[2] * pz;
            m.m13 = pivot[1] + r[3] * px + r[4] * py + r[5] * pz;
            m.m23 = pivot[2] + r[6] * px + r[7] * py + r[8] * pz;

            float x0 = m.m00;
            float y0 = m.m10;
            float z0 = m.m20;
            m.m00 = r[0] * x0 + r[1] * y0 + r[2] * z0;
            m.m10 = r[3] * x0 + r[4] * y0 + r[5] * z0;
            m.m20 = r[6] * x0 + r[7] * y0 + r[8] * z0;

            float x1 = m.m01;
            float y1 = m.m11;
            float z1 = m.m21;
            m.m01 = r[0] * x1 + r[1] * y1 + r[2] * z1;
            m.m11 = r[3] * x1 + r[4] * y1 + r[5] * z1;
            m.m21 = r[6] * x1 + r[7] * y1 + r[8] * z1;

            float x2 = m.m02;
            float y2 = m.m12;
            float z2 = m.m22;
            m.m02 = r[0] * x2 + r[1] * y2 + r[2] * z2;
            m.m12 = r[3] * x2 + r[4] * y2 + r[5] * z2;
            m.m22 = r[6] * x2 + r[7] * y2 + r[8] * z2;
        }
    }
}
