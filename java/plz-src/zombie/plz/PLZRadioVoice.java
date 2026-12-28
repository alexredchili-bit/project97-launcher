package zombie.plz;

import java.util.HashMap;
import java.util.Map;

public final class PLZRadioVoice {
    public static final long GAP_RESET_MS = 300L;
    public static final long FORGET_MS = 10000L;

    private static final double HIGH_PASS_HZ = 320.0;
    private static final double LOW_PASS_HZ = 3000.0;
    private static final float DRIVE = 1.5F;
    private static final int STAGES = 3;
    private static final double[] Q = { 0.70710678, 0.54119610, 1.30656296 };

    private static volatile boolean filterEnabled = true;

    private static final class Speaker {
        int freq;
        long heardAt;
        final float[][] state = new float[STAGES][2];
    }

    // Written on the voice thread, read from Lua on the main one.
    private static final HashMap<Short, Speaker> SPEAKERS = new HashMap<>();

    private static final float[][] coeffs = new float[STAGES][5];
    private static int coeffRate;

    private PLZRadioVoice() {
    }

    @FunctionalInterface
    public interface SpeakerVisitor {
        void visit(short onlineId, int freq, long ageMs);
    }

    public static void setFilterEnabled(boolean on) {
        filterEnabled = on;
    }

    public static boolean isFilterEnabled() {
        return filterEnabled;
    }

    public static void receive(short onlineId, int freq, byte[] pcm, int sampleRate, long now) {
        synchronized (SPEAKERS) {
            Speaker speaker = SPEAKERS.get(onlineId);
            if (speaker == null) {
                speaker = new Speaker();
                SPEAKERS.put(onlineId, speaker);
            } else if (now - speaker.heardAt > GAP_RESET_MS) {
                for (float[] stage : speaker.state) {
                    stage[0] = 0.0F;
                    stage[1] = 0.0F;
                }
            }
            speaker.freq = freq;
            speaker.heardAt = now;
            if (filterEnabled && sampleRate > 0) {
                filter(speaker.state, pcm, sampleRate);
            }
        }
    }

    public static void forEachSpeaker(long now, long maxAgeMs, SpeakerVisitor visitor) {
        synchronized (SPEAKERS) {
            SPEAKERS.values().removeIf(speaker -> now - speaker.heardAt > FORGET_MS);
            for (Map.Entry<Short, Speaker> entry : SPEAKERS.entrySet()) {
                long age = now - entry.getValue().heardAt;
                if (age <= maxAgeMs) {
                    visitor.visit(entry.getKey(), entry.getValue().freq, age);
                }
            }
        }
    }

    public static void clear() {
        synchronized (SPEAKERS) {
            SPEAKERS.clear();
        }
    }

    private static void filter(float[][] state, byte[] pcm, int sampleRate) {
        if (sampleRate != coeffRate) {
            design(sampleRate);
        }
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            float x = (short)((pcm[i] & 0xFF) | (pcm[i + 1] << 8)) / 32768.0F;
            for (int stage = 0; stage < STAGES; stage++) {
                float[] c = coeffs[stage];
                float[] z = state[stage];
                float y = c[0] * x + z[0];
                z[0] = c[1] * x - c[3] * y + z[1];
                z[1] = c[2] * x - c[4] * y;
                x = y;
            }
            int out = Math.round((float)Math.tanh(x * DRIVE) * 32767.0F);
            pcm[i] = (byte)out;
            pcm[i + 1] = (byte)(out >> 8);
        }
    }

    private static void design(int sampleRate) {
        for (int stage = 0; stage < STAGES; stage++) {
            boolean highPass = stage == 0;
            double cutoff = highPass ? HIGH_PASS_HZ : Math.min(LOW_PASS_HZ, sampleRate * 0.45);
            double w0 = 2.0 * Math.PI * cutoff / sampleRate;
            double cos = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * Q[stage]);
            double b1 = highPass ? -(1.0 + cos) : 1.0 - cos;
            double b0 = Math.abs(b1) / 2.0;
            double a0 = 1.0 + alpha;
            coeffs[stage][0] = (float)(b0 / a0);
            coeffs[stage][1] = (float)(b1 / a0);
            coeffs[stage][2] = (float)(b0 / a0);
            coeffs[stage][3] = (float)(-2.0 * cos / a0);
            coeffs[stage][4] = (float)((1.0 - alpha) / a0);
        }
        coeffRate = sampleRate;
    }
}
