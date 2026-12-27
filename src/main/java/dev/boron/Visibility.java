package dev.boron;

/** Positive support vertex of an axis-aligned box against six inward planes. */
public final class Visibility {
    private Visibility() {}

    public static boolean visible(float[][] planes, double x0, double y0, double z0,
                                  double x1, double y1, double z1) {
        // Callers of the public API can supply reversed endpoints.
        if (x0 > x1) { double t = x0; x0 = x1; x1 = t; }
        if (y0 > y1) { double t = y0; y0 = y1; y1 = t; }
        if (z0 > z1) { double t = z0; z0 = z1; z1 = t; }
        for (int i = 0; i < 6; i++) {
            float[] plane = planes[i];
            double x = plane[0], y = plane[1], z = plane[2];
            double distance = x * (x < 0 ? x0 : x1) + y * (y < 0 ? y0 : y1)
                    + z * (z < 0 ? z0 : z1) + plane[3];
            if (distance > 0) continue;
            if (!Double.isNaN(distance) || !exceptional(plane, x0, y0, z0, x1, y1, z1)) return false;
        }
        return true;
    }

    private static boolean exceptional(float[] p, double a, double b, double c, double x, double y, double z) {
        for (int k = 0; k < 8; k++) {
            if (p[0] * ((k & 1) == 0 ? a : x) + p[1] * ((k & 2) == 0 ? b : y)
                    + p[2] * ((k & 4) == 0 ? c : z) + p[3] > 0) return true;
        }
        return false;
    }
}
