package zombie.plz;

import zombie.core.Color;

public final class PLZDyeBlend {
    private PLZDyeBlend() {
    }

    public static Color lerp(Color a, Color b, float delta, Color dest) {
        float r = a.r * (1.0f - delta) + b.r * delta;
        float g = a.g * (1.0f - delta) + b.g * delta;
        float bl = a.b * (1.0f - delta) + b.b * delta;
        float al = a.a * (1.0f - delta) + b.a * delta;
        dest.r = r;
        dest.g = g;
        dest.b = bl;
        dest.a = al;
        return dest;
    }
}
