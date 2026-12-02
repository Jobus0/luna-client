import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import luna.BilinearSampling;

/**
 * Scales software-rendered interface images into a reusable desktop and browser buffer.
 *
 * @author lare96
 */
final class InterfaceImageScaler {
    private final int sourceWidth;
    private final int sourceHeight;
    private final BilinearSampling.Axis columns;
    private final BilinearSampling.Axis rows;
    private final boolean alpha;
    private final BufferedImage output;
    private final int[] outputPixels;

    InterfaceImageScaler(int sourceWidth, int sourceHeight, int width, int height, boolean alpha) {
        this.sourceWidth = sourceWidth;
        this.sourceHeight = sourceHeight;
        this.alpha = alpha;
        columns = BilinearSampling.Axis.forPixelArt(sourceWidth, width);
        rows = BilinearSampling.Axis.forPixelArt(sourceHeight, height);
        output = new BufferedImage(width, height, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        outputPixels = pixels(output);
    }

    boolean fits(int sourceWidth, int sourceHeight, int width, int height) {
        return this.sourceWidth == sourceWidth && this.sourceHeight == sourceHeight
                && output.getWidth() == width && output.getHeight() == height;
    }

    BufferedImage image() {
        return output;
    }

    void scale(BufferedImage source) {
        scale(pixels(source));
    }

    void scale(int[] source) {
        int width = output.getWidth();
        int height = output.getHeight();
        for (int y = 0, offset = 0; y < height; y++, offset += width) {
            int sourceY = rows.first(y);
            int top = Math.clamp(sourceY, 0, sourceHeight - 1) * sourceWidth;
            int bottom = Math.clamp(sourceY + 1, 0, sourceHeight - 1) * sourceWidth;
            int weightY = rows.weight(y);
            for (int x = 0; x < width; x++) {
                int sourceX = columns.first(x);
                int left = Math.clamp(sourceX, 0, sourceWidth - 1);
                int weightX = columns.weight(x);
                int topLeft = source[top + left];
                if ((weightX | weightY) == 0) {
                    outputPixels[offset + x] = topLeft;
                    continue;
                }
                int right = Math.clamp(sourceX + 1, 0, sourceWidth - 1);
                int topRight = source[top + right];
                int bottomLeft = source[bottom + left];
                int bottomRight = source[bottom + right];
                outputPixels[offset + x] = alpha
                        ? BilinearSampling.argb(topLeft, topRight, bottomLeft, bottomRight, weightX, weightY)
                        : BilinearSampling.rgb(topLeft, topRight, bottomLeft, bottomRight, weightX, weightY);
            }
        }
    }

    private static int[] pixels(BufferedImage image) {
        return ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
    }
}
