package dev.astatin.theme;

import dev.astatin.render.UiFont;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Inter, rendered by Minecraft's own text engine. The bundled TrueType files are
 * exposed to the game as regular font definitions (see
 * {@code assets/astatin/font/ui_*.json}), so the fallback renderer draws the same
 * typeface as Skija instead of Minecraft's pixel font.
 *
 * Glyphs are baked per whole pixel size and drawn with only a small residual
 * scale, which keeps them crisp with the nearest-sampled font atlas.
 */
public final class MinecraftFont implements UiFont {
    /** Pixel sizes that have a bundled font definition. */
    private static final int[] BUCKETS = {
            5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 16, 18, 20, 24, 28, 32, 36, 40, 44, 48
    };
    /** Inter: ascender 0.969 em, descender 0.242 em. */
    private static final float ASCENT = 0.969f;
    private static final float DESCENT = 0.242f;
    private static final int CACHE_LIMIT = 4096;

    private static final Map<String, Component> COMPONENTS = new HashMap<>();
    private static String identifierPrefix = "ui_regular_";

    private final Fonts.Weight weight;
    private final float size;
    private final int bucket;
    private final float scale;
    private final Identifier id;
    private final Style style;

    public MinecraftFont(Fonts.Weight weight, float size) {
        this.weight = weight;
        this.size = size;
        this.bucket = bucketFor(size);
        this.scale = size / bucket;
        String face = weight == Fonts.Weight.REGULAR ? "regular" : "semibold";
        this.id = Identifier.fromNamespaceAndPath("astatin", "ui_" + face + "_" + bucket);
        this.style = Style.EMPTY.withFont(new FontDescription.Resource(id));
    }

    /** True when the bundled font definitions are loaded and usable. */
    public static boolean available() {
        Font font = font();
        if (font == null) {
            return false;
        }
        try {
            MinecraftFont probe = new MinecraftFont(Fonts.Weight.REGULAR, 12f);
            // A missing font renders as nothing and measures as zero width.
            return font.width(probe.component("Astatin")) > 4;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Font font() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? null : mc.font;
    }

    private static int bucketFor(float size) {
        int best = BUCKETS[0];
        float bestDistance = Float.MAX_VALUE;
        for (int candidate : BUCKETS) {
            float distance = Math.abs(candidate - size);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    public Component component(String text) {
        String key = identifierPrefix + bucket + '\u0000' + text;
        Component cached = COMPONENTS.get(key);
        if (cached != null) {
            return cached;
        }
        if (COMPONENTS.size() > CACHE_LIMIT) {
            COMPONENTS.clear();
        }
        Component component = Component.literal(text).withStyle(style);
        COMPONENTS.put(key, component);
        return component;
    }

    /** The baked pixel size; glyphs should be drawn in this space. */
    public int bucket() {
        return bucket;
    }

    /** Residual scale applied on top of the baked size. */
    public float pixelScale() {
        return scale;
    }

    /** Distance from the top of the line box to the baseline, in baked pixels. */
    public float bucketAscent() {
        return ASCENT * bucket;
    }

    @Override
    public UiFont scaled(float factor) {
        if (Math.abs(factor - 1f) < 0.01f) {
            return this;
        }
        return new MinecraftFont(weight, Math.max(4f, size * factor));
    }

    @Override
    public float measureWidth(String text) {
        Font font = font();
        if (font == null || text == null || text.isEmpty()) {
            return 0f;
        }
        return font.width(component(text)) * scale;
    }

    @Override
    public float ascent() {
        return -ASCENT * size;
    }

    @Override
    public float descent() {
        return DESCENT * size;
    }

    public Fonts.Weight weight() {
        return weight;
    }

    public float size() {
        return size;
    }

    @Override
    public String toString() {
        return "MinecraftFont[" + weight + " " + size + "]";
    }
}
