import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;

/**
 * Rounds the resizable panels while retaining their original dimensions, pixels and drawing coordinates.
 *
 * @author lare96
 */
public final class ResizableUi {

    public static final int NONE = -1;
    public static final int MINIMAP = 3;

    private static final int CORNER_RADIUS = 20;

    public final Rectangle inventoryBounds;
    public final Rectangle chatboxBounds;
    public final Rectangle minimapBounds;

    private final Panel inventory;
    private final Panel chatbox;
    private final Panel minimap;

    public ResizableUi(ClientLayout layout, int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Expected positive window dimensions");
        }
        inventoryBounds = new Rectangle(layout.inventoryBlock);
        chatboxBounds = new Rectangle(layout.chatboxBlock);
        minimapBounds = new Rectangle(layout.minimap);
        inventory = new Panel(layout.inventoryBlock, inventoryBounds, CORNER_RADIUS, false, ResizableSidebar.enabled());
        chatbox = new Panel(layout.chatboxBlock, chatboxBounds, CORNER_RADIUS);
        minimap = new Panel(layout.minimap, minimapBounds, 12, ResizableMinimap.enabled());
    }

    /**
     * Places viewport chat immediately above the displayed chat panel.
     */
    public int privateChatY() {
        return chatboxBounds.y - 28;
    }

    /**
     * Removes the previous frame while retaining the native panel buffers.
     */
    public void beginFrame() {
        inventory.clear();
        chatbox.clear();
        minimap.clear();
    }

    /**
     * Clears a single retained panel buffer and marks its rounded composite dirty.
     */
    public void clearPanel(int panelCode) {
        panel(panelCode).clear();
    }

    /**
     * Creates a panel graphics context accepting the existing layout's global drawing coordinates.
     * The caller disposes this context after drawing.
     */
    public Graphics2D graphicsFor(int panelCode, int alpha) {
        Panel panel = panel(panelCode);
        panel.dirty = true;
        Graphics2D graphics = panel.image.createGraphics();
        graphics.translate(-panel.source.x, -panel.source.y);
        graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC,
                Math.max(0, Math.min(ClientLayout.OPAQUE, alpha)) / (float) ClientLayout.OPAQUE));
        return graphics;
    }

    /**
     * Copies a native software-rendered component directly into its panel buffer.
     */
    public void drawPixels(int[] pixels, int width, int height, Rectangle logicalArea, int panelCode, int alpha) {
        if (width <= 0 || height <= 0 || (long) width * height > pixels.length
                || logicalArea.width != width || logicalArea.height != height) {
            throw new IllegalArgumentException("Pixel data does not match the component dimensions");
        }
        Panel panel = panel(panelCode);
        int dstX = logicalArea.x - panel.source.x;
        int dstY = logicalArea.y - panel.source.y;
        int srcX = 0;
        int srcY = 0;
        int copyWidth = width;
        int copyHeight = height;
        if (dstX < 0) {
            srcX = -dstX;
            copyWidth += dstX;
            dstX = 0;
        }
        if (dstY < 0) {
            srcY = -dstY;
            copyHeight += dstY;
            dstY = 0;
        }
        int panelWidth = panel.source.width;
        int panelHeight = panel.source.height;
        if (dstX + copyWidth > panelWidth) {
            copyWidth = panelWidth - dstX;
        }
        if (dstY + copyHeight > panelHeight) {
            copyHeight = panelHeight - dstY;
        }
        if (copyWidth <= 0 || copyHeight <= 0) {
            return;
        }
        int clampedAlpha = Math.max(0, Math.min(ClientLayout.OPAQUE, alpha));
        int alphaByte = clampedAlpha == ClientLayout.OPAQUE ? 255
                : Math.round(255f * clampedAlpha / (float) ClientLayout.OPAQUE);
        int alphaMask = alphaByte << 24;
        int[] target = panel.imagePixels;
        for (int row = 0; row < copyHeight; row++) {
            int srcRow = (srcY + row) * width + srcX;
            int dstRow = (dstY + row) * panelWidth + dstX;
            for (int col = 0; col < copyWidth; col++) {
                target[dstRow + col] = alphaMask | (pixels[srcRow + col] & 0xffffff);
            }
        }
        panel.dirty = true;
    }

    /**
     * Copies each completed panel at its native size, without resampling any artwork or text.
     */
    public void present(Graphics2D target) {
        Graphics2D graphics = (Graphics2D) target.create();
        try {
            graphics.setComposite(AlphaComposite.SrcOver);
            chatbox.present(graphics);
            inventory.present(graphics);
            minimap.present(graphics);
        } finally {
            graphics.dispose();
        }
    }

    /**
     * Identifies the displayed panel beneath a screen coordinate, keeping its full control rectangle reserved.
     */
    public int panelAt(int screenX, int screenY) {
        if (inventoryBounds.contains(screenX, screenY) && (!ResizableSidebar.enabled()
                || ResizableSidebar.contains(screenX - inventoryBounds.x, screenY - inventoryBounds.y))) return ClientLayout.AREA_INVENTORY;
        if (chatboxBounds.contains(screenX, screenY)) return ClientLayout.AREA_CHATBOX;
        if (minimapBounds.contains(screenX, screenY)
                && (!ResizableMinimap.enabled() || ResizableMinimap.contains(screenX - minimapBounds.x, screenY - minimapBounds.y))) return MINIMAP;
        return NONE;
    }

    /**
     * Maps native input according to its owning drag or menu before considering the panel under the pointer.
     */
    public Point mapInput(int screenX, int screenY, int dragArea, boolean menuActive, int menuArea) {
        if (screenX == -1 && screenY == -1) return new Point(-1, -1);
        int area = dragArea != NONE ? dragArea : menuActive ? menuArea : panelAt(screenX, screenY);
        return toLogical(screenX, screenY, area);
    }

    /**
     * Converts screen input to native layout coordinates, including positions outside a dragged panel.
     */
    public Point toLogical(int screenX, int screenY, int panelCode) {
        if (panelCode != NONE && panelCode != ClientLayout.AREA_VIEWPORT) panel(panelCode);
        return new Point(screenX, screenY);
    }

    /**
     * Converts a native coordinate to its screen position.
     */
    public Point toScreen(int logicalX, int logicalY, int panelCode) {
        if (panelCode != NONE && panelCode != ClientLayout.AREA_VIEWPORT) panel(panelCode);
        return new Point(logicalX, logicalY);
    }

    private Panel panel(int code) {
        if (code == ClientLayout.AREA_INVENTORY) return inventory;
        if (code == ClientLayout.AREA_CHATBOX) return chatbox;
        if (code == MINIMAP) return minimap;
        throw new IllegalArgumentException("Unknown panel: " + code);
    }

    /**
     * Retains one native panel and a reusable rounded presentation buffer.
     *
     * @author lare96
     */
    private static final class Panel {
        private final Rectangle source;
        private final Rectangle destination;
        private final BufferedImage image;
        private final BufferedImage rounded;
        private final int[] imagePixels;
        private final int[] roundedPixels;
        private final byte[] maskAlpha;
        private final int[] borderIndices;
        private final int[] borderArgb;
        private boolean dirty = true;

        private Panel(Rectangle source, Rectangle destination, int topLeftRadius) {
            this(source, destination, topLeftRadius, false);
        }

        private Panel(Rectangle source, Rectangle destination, int topLeftRadius, boolean circularMinimap) {
            this(source, destination, topLeftRadius, circularMinimap, false);
        }

        private Panel(Rectangle source, Rectangle destination, int topLeftRadius, boolean circularMinimap, boolean cutSidebar) {
            this.source = new Rectangle(source);
            this.destination = destination;
            image = new BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_ARGB);
            rounded = new BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_ARGB);
            imagePixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            roundedPixels = ((DataBufferInt) rounded.getRaster().getDataBuffer()).getData();
            BufferedImage mask = new BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = mask.createGraphics();
            try {
                if (!cutSidebar) {
                    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                }
                graphics.setColor(java.awt.Color.WHITE);
                Area outline = circularMinimap
                        ? ResizableMinimap.outline()
                        : cutSidebar ? ResizableSidebar.outline()
                        : new Area(new RoundRectangle2D.Double(0, 0, source.width, source.height,
                                CORNER_RADIUS * 2, CORNER_RADIUS * 2));
                if (circularMinimap) {
                    // The desktop outline includes the compass.
                } else if (!cutSidebar && topLeftRadius != CORNER_RADIUS) {
                    // The minimap's 33x33 compass needs a tighter top-left curve.
                    Area cornerBounds = new Area(new Rectangle(0, 0, CORNER_RADIUS, CORNER_RADIUS));
                    outline.subtract(cornerBounds);
                    Area corner = new Area(new RoundRectangle2D.Double(0, 0,
                            CORNER_RADIUS * 2, CORNER_RADIUS * 2, topLeftRadius * 2, topLeftRadius * 2));
                    corner.intersect(cornerBounds);
                    outline.add(corner);
                }
                graphics.fill(outline);
            } finally {
                graphics.dispose();
            }
            int[] maskPixels = ((DataBufferInt) mask.getRaster().getDataBuffer()).getData();
            maskAlpha = new byte[maskPixels.length];
            for (int index = 0; index < maskPixels.length; index++) {
                maskAlpha[index] = (byte) (maskPixels[index] >>> 24);
            }
            if (circularMinimap) {
                BufferedImage border = new BufferedImage(source.width, source.height, BufferedImage.TYPE_INT_ARGB);
                Graphics2D borderGraphics = border.createGraphics();
                try {
                    borderGraphics.setComposite(AlphaComposite.SrcOver);
                    ResizableMinimap.drawBorder(borderGraphics);
                } finally {
                    borderGraphics.dispose();
                }
                int[] borderPixels = ((DataBufferInt) border.getRaster().getDataBuffer()).getData();
                int count = 0;
                for (int pixel : borderPixels) {
                    if ((pixel >>> 24) != 0) count++;
                }
                borderIndices = new int[count];
                borderArgb = new int[count];
                int out = 0;
                for (int index = 0; index < borderPixels.length; index++) {
                    int pixel = borderPixels[index];
                    if ((pixel >>> 24) != 0) {
                        borderIndices[out] = index;
                        borderArgb[out] = pixel;
                        out++;
                    }
                }
            } else {
                borderIndices = null;
                borderArgb = null;
            }
        }

        private void clear() {
            Arrays.fill(imagePixels, 0);
            dirty = true;
        }

        private void present(Graphics2D target) {
            if (dirty) {
                int[] src = imagePixels;
                int[] dst = roundedPixels;
                byte[] alpha = maskAlpha;
                for (int index = 0; index < src.length; index++) {
                    int mask = alpha[index] & 0xff;
                    if (mask == 0) {
                        dst[index] = 0;
                    } else if (mask == 255) {
                        dst[index] = src[index];
                    } else {
                        int value = src[index];
                        int outAlpha = ((value >>> 24) * mask + 127) / 255;
                        dst[index] = (outAlpha << 24) | (value & 0xffffff);
                    }
                }
                if (borderIndices != null) {
                    for (int index = 0; index < borderIndices.length; index++) {
                        int pixelIndex = borderIndices[index];
                        int overlay = borderArgb[index];
                        int sa = overlay >>> 24;
                        if (sa == 255) {
                            dst[pixelIndex] = overlay;
                        } else {
                            int under = dst[pixelIndex];
                            int da = under >>> 24;
                            if (da == 0) {
                                dst[pixelIndex] = overlay;
                            } else {
                                int daRem = (da * (255 - sa) + 127) / 255;
                                int outA = sa + daRem;
                                int sr = (overlay >> 16) & 255;
                                int sg = (overlay >> 8) & 255;
                                int sb = overlay & 255;
                                int dr = (under >> 16) & 255;
                                int dg = (under >> 8) & 255;
                                int db = under & 255;
                                int r = (sr * sa + dr * daRem + outA / 2) / outA;
                                int g = (sg * sa + dg * daRem + outA / 2) / outA;
                                int b = (sb * sa + db * daRem + outA / 2) / outA;
                                dst[pixelIndex] = (outA << 24) | (r << 16) | (g << 8) | b;
                            }
                        }
                    }
                }
                dirty = false;
            }
            target.drawImage(rounded, destination.x, destination.y, null);
        }
    }
}
