import dev.boron.Visibility;
import worldline.Probe;

public final class WorldlineProbe implements Probe {
    public String projection() { return "open-cube-v1"; }
    public String observe(String input) {
        String[] cells = input.split(" ", -1);
        if (cells.length != 6) throw new IllegalArgumentException("two corners required");
        double[] p = new double[6];
        float[][] planes = new float[6][4];
        for (int i = 0; i < 6; i++) {
            p[i] = Double.parseDouble(cells[i]);
            planes[i][i/2] = i%2 == 0 ? 1 : -1;
            planes[i][3] = 1;
        }
        return Boolean.toString(Visibility.visible(planes, p[0],p[1],p[2],p[3],p[4],p[5]));
    }
}
