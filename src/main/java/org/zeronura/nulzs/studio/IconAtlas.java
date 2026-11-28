package org.zeronura.nulzs.studio;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.gui.Gui;
import org.zeronura.nulzs.render.Texture;
import org.zeronura.nulzs.ui.Rect;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.lwjgl.stb.STBImage.stbi_failure_reason;
import static org.lwjgl.stb.STBImage.stbi_image_free;
import static org.lwjgl.stb.STBImage.stbi_load_from_memory;

/** Stores the editor's rasterized vector glyphs in a single texture. */
final class IconAtlas {

    private static final String RESOURCE = "/editor/icons.png";
    private static final int GRID = 24;
    private static final int CELL = 64;
    private static final int COLUMNS = 16;
    private static final int WIDTH = CELL * COLUMNS;
    private static final int ROWS = (Icon.values().length + COLUMNS - 1) / COLUMNS;
    // A power-of-two atlas keeps icon boundaries aligned at the mip levels used by the editor.
    private static final int HEIGHT = CELL * Integer.highestOneBit(2 * ROWS - 1);

    private final Texture texture;

    IconAtlas() {
        try (var stream = IconAtlas.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IOException("Missing " + RESOURCE);
            }
            byte[] bytes = stream.readAllBytes();
            ByteBuffer encoded = MemoryUtil.memAlloc(bytes.length);
            try (var stack = MemoryStack.stackPush()) {
                encoded.put(bytes).flip();
                var width = stack.mallocInt(1);
                var height = stack.mallocInt(1);
                ByteBuffer pixels = stbi_load_from_memory(encoded, width, height, stack.mallocInt(1), 4);
                if (pixels == null) {
                    throw new IOException("Cannot decode " + RESOURCE + ": " + stbi_failure_reason());
                }
                try {
                    if (width.get(0) != WIDTH || height.get(0) != HEIGHT) {
                        throw new IOException("Unexpected atlas size in " + RESOURCE);
                    }
                    texture = Texture.fromPixels(pixels, WIDTH, HEIGHT);
                } finally {
                    stbi_image_free(pixels);
                }
            } finally {
                MemoryUtil.memFree(encoded);
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException("Could not load editor icons", e);
        }
    }

    /** Rebuilds the bundled atlas after an edit to {@link Icon}. Run outside the GLFW process. */
    public static void main(String[] args) throws IOException {
        Path target = Path.of("src/main/resources" + RESOURCE);
        Files.createDirectories(target.getParent());
        ImageIO.write(bake(), "png", target.toFile());
    }

    private static BufferedImage bake() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            graphics.setColor(java.awt.Color.WHITE);
            for (Icon icon : Icon.values()) {
                Path2D.Float strokes = path(icon.strokes);
                Path2D.Float fills = path(icon.fills);
                AffineTransform opticalFit = opticalFit(icon, strokes, fills);
                graphics.setTransform(AffineTransform.getTranslateInstance(cellX(icon), cellY(icon)));
                graphics.scale((double) CELL / GRID, (double) CELL / GRID);
                graphics.draw(opticalFit.createTransformedShape(strokes));
                graphics.fill(opticalFit.createTransformedShape(fills));
            }
        } finally {
            graphics.dispose();
        }

        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) {
            // White even outside the glyph so texture filtering averages alpha without darkening the stroke.
            pixels[i] |= 0x00FFFFFF;
        }
        return image;
    }

    /** Fits the actual drawn shape while keeping the stroke width independent of each path's original size. */
    private static AffineTransform opticalFit(Icon icon, Path2D strokes, Path2D fills) {
        AffineTransform fit = new AffineTransform();
        if (icon == Icon.CIRCLE) {
            return fit;
        }
        Path2D.Float flattened = new Path2D.Float();
        flattened.append(strokes.getPathIterator(null, 0.1), false);
        flattened.append(fills.getPathIterator(null, 0.1), false);
        Rectangle2D bounds = flattened.getBounds2D();
        double span = switch (icon) {
            case PLAY, PAUSE, STEP -> 16.5;
            case STOP -> 14.5;
            default -> 17.5;
        };
        double scale = span / Math.max(bounds.getWidth(), bounds.getHeight());
        fit.translate(GRID * 0.5, GRID * 0.5);
        fit.scale(scale, scale);
        fit.translate(-bounds.getCenterX(), -bounds.getCenterY());
        return fit;
    }

    void draw(Gui gui, Icon icon, float x, float y, float size, Color tint) {
        float scale = gui.scale();
        int pixels = Math.max(1, Math.round(size * scale));
        float left = Math.round((x + size * 0.5f) * scale - pixels * 0.5f) / scale;
        float top = Math.round((y + size * 0.5f) * scale - pixels * 0.5f) / scale;
        float side = pixels / scale;
        float u = cellX(icon);
        float v = cellY(icon);
        gui.image(texture, new Rect(left, top, side, side),
                u / WIDTH, v / HEIGHT, (u + CELL) / WIDTH, (v + CELL) / HEIGHT, tint);
    }

    void delete() {
        texture.delete();
    }

    private static int cellX(Icon icon) {
        return icon.ordinal() % COLUMNS * CELL;
    }

    private static int cellY(Icon icon) {
        return icon.ordinal() / COLUMNS * CELL;
    }

    /** Absolute path commands, with O for an ellipse and R for a rounded rectangle. */
    private static Path2D.Float path(String data) {
        Path2D.Float path = new Path2D.Float();
        if (data.isEmpty()) {
            return path;
        }
        String[] tokens = data.split(" ");
        for (int i = 0; i < tokens.length;) {
            switch (tokens[i++]) {
                case "M" -> path.moveTo(number(tokens[i++]), number(tokens[i++]));
                case "L" -> path.lineTo(number(tokens[i++]), number(tokens[i++]));
                case "Q" -> path.quadTo(number(tokens[i++]), number(tokens[i++]), number(tokens[i++]), number(tokens[i++]));
                case "C" -> path.curveTo(number(tokens[i++]), number(tokens[i++]), number(tokens[i++]), number(tokens[i++]),
                        number(tokens[i++]), number(tokens[i++]));
                case "Z" -> path.closePath();
                case "O" -> {
                    float x = number(tokens[i++]), y = number(tokens[i++]);
                    float rx = number(tokens[i++]), ry = number(tokens[i++]);
                    path.append(new Ellipse2D.Float(x - rx, y - ry, 2f * rx, 2f * ry), false);
                }
                case "R" -> {
                    float x = number(tokens[i++]), y = number(tokens[i++]);
                    float w = number(tokens[i++]), h = number(tokens[i++]);
                    float diameter = 2f * number(tokens[i++]);
                    path.append(new RoundRectangle2D.Float(x, y, w, h, diameter, diameter), false);
                }
                default -> throw new IllegalArgumentException("Invalid icon path: " + data);
            }
        }
        return path;
    }

    private static float number(String token) {
        return Float.parseFloat(token);
    }
}
