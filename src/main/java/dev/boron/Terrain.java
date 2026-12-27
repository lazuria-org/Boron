package dev.boron;

/** Section meshing only. Neighbors always read the unchanged region. */
public final class Terrain {
    private Terrain() {}

    public interface Blocks {
        int at(int x, int y, int z);
        default float brightness(int x, int y, int z) { return 0; }
    }

    // Start with plain, opaque Beta cubes. Never infer opacity from an unknown ID.
    public static boolean cube(int id) {
        switch (id) {
            case 1:  // stone
            case 3:  // dirt
            case 4:  // cobblestone
            case 12: // sand
            case 13: // gravel
            case 14: // gold ore
            case 15: // iron ore
            case 16: // coal ore
            case 21: // lapis ore
            case 24: // sandstone
                return true;
            default:
                return false;
        }
    }

    public static boolean opaque(int id) {
        return id == 2 || id == 7 || cube(id); // grass and bedrock also block a face
    }

    /** The adapter binds both reads to the original view at class load, without a per-block wrapper. */
    public static int sample(Blocks view, int x, int y, int z) {
        int id = view.at(x, y, z);
        if (!cube(id) || y <= 0 || y >= 127) return id;
        if (!opaque(view.at(x-1,y,z)) || !opaque(view.at(x+1,y,z))
                || !opaque(view.at(x,y-1,z)) || !opaque(view.at(x,y+1,z))
                || !opaque(view.at(x,y,z-1)) || !opaque(view.at(x,y,z+1))) return id;
        // Sampling light also records whether this section sees sky light.
        view.brightness(x, y, z);
        return 0;
    }
}
