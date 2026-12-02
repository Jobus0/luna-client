package luna;

/**
 * Filters scaled software-rendered interface pixels, including transparent edges.
 *
 * @author lare96
 */
public final class BilinearSampling {
    private static final int ONE = 128;
    private static final int AREA = ONE * ONE;

    private BilinearSampling() {
    }

    public static int rgb(int topLeft, int topRight, int bottomLeft, int bottomRight, int x, int y) {
        int top = mixRgb(topLeft, topRight, x);
        int bottom = mixRgb(bottomLeft, bottomRight, x);
        return mixRgb(top, bottom, y);
    }

    public static int argb(int topLeft, int topRight, int bottomLeft, int bottomRight, int x, int y) {
        int alphaBits = (topLeft & topRight & bottomLeft & bottomRight) >>> 24;
        if (alphaBits == 255) return 0xff000000 | rgb(topLeft, topRight, bottomLeft, bottomRight, x, y);
        if ((topLeft | topRight | bottomLeft | bottomRight) >>> 24 == 0) return 0;
        int a = (topLeft >>> 24) * (ONE - x) * (ONE - y);
        int b = (topRight >>> 24) * x * (ONE - y);
        int c = (bottomLeft >>> 24) * (ONE - x) * y;
        int d = (bottomRight >>> 24) * x * y;
        int total = a + b + c + d;
        if (total == 0) return 0;
        int red = channel(topLeft >>> 16, topRight >>> 16, bottomLeft >>> 16, bottomRight >>> 16, a, b, c, d, total);
        int green = channel(topLeft >>> 8, topRight >>> 8, bottomLeft >>> 8, bottomRight >>> 8, a, b, c, d, total);
        int blue = channel(topLeft, topRight, bottomLeft, bottomRight, a, b, c, d, total);
        return ((total + AREA / 2) / AREA << 24) | (red << 16) | (green << 8) | blue;
    }

    public static int coverage(int topLeft, int topRight, int bottomLeft, int bottomRight, int x, int y) {
        int top = topLeft * (ONE - x) + topRight * x;
        int bottom = bottomLeft * (ONE - x) + bottomRight * x;
        return (top * (ONE - y) + bottom * y + AREA / 2) / AREA;
    }

    private static int mixRgb(int first, int second, int weight) {
        int inverse = ONE - weight;
        int redBlue = (first & 0xff00ff) * inverse + (second & 0xff00ff) * weight + 0x00400040;
        int green = (first & 0xff00) * inverse + (second & 0xff00) * weight + 0x4000;
        return ((redBlue >>> 7) & 0xff00ff) | ((green >>> 7) & 0xff00);
    }

    private static int channel(int a, int b, int c, int d, int w0, int w1, int w2, int w3, int total) {
        return ((a & 255) * w0 + (b & 255) * w1 + (c & 255) * w2 + (d & 255) * w3 + total / 2) / total;
    }

    /**
     * Caches the two source samples and interpolation weight for each destination pixel.
     *
     * @author lare96
     */
    public static final class Axis {
        private final int[] positions;
        private final int[] weights;

        public static Axis forPixelArt(int sourceSize, int targetSize) {
            return new Axis(sourceSize, targetSize);
        }

        private Axis(int sourceSize, int targetSize) {
            positions = new int[targetSize];
            weights = new int[targetSize];
            double ratio = sourceSize / (double) targetSize;
            for (int pixel = 0; pixel < targetSize; pixel++) {
                double source = (pixel + .5) * ratio - .5;
                int start = (int) Math.floor(source);
                double fraction = source - start;
                if (ratio < 1) {
                    // Blend only the part of the display pixel that crosses the source pixel's edge.
                    fraction = Math.clamp(.5 + (fraction - .5) / ratio, 0, 1);
                }
                int weight = (int) Math.round(fraction * ONE);
                positions[pixel] = weight == ONE ? start + 1 : start;
                weights[pixel] = weight == ONE ? 0 : weight;
            }
        }

        public int first(int destination) {
            return positions[destination];
        }

        public int weight(int destination) {
            return weights[destination];
        }
    }
}
