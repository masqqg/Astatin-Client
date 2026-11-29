package dev.astatin.hud;

import dev.astatin.config.ConfigData;
import dev.astatin.render.Render2D;
import dev.astatin.theme.Fonts;
import dev.astatin.theme.Theme;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Owns the HUD widgets, their persisted positions and the edit overlay. Screen
 * coordinates are derived from normalized anchors so a resize never throws the
 * layout away.
 */
public final class HudManager {
    private final List<HudElement> elements = new ArrayList<>();
    private final Map<String, HudElement> byId = new LinkedHashMap<>();

    public HudManager() {
        add(new WatermarkElement());
        add(new PotionsElement());
        add(new KeystrokesElement());
        add(new CpsElement());
        add(new ArmorElement());
        add(new CoordsElement());
    }

    private void add(HudElement element) {
        elements.add(element);
        byId.put(element.id, element);
    }

    public List<HudElement> elements() {
        return elements;
    }

    public HudElement get(String id) {
        return byId.get(id);
    }

    public void ensureDefaults(float screenWidth, float screenHeight, ConfigData config) {
        for (HudElement element : elements) {
            ConfigData.HudState state = config.hud(element.id);
            if (state == null) {
                state = defaultState(element, screenWidth, screenHeight);
                config.hud.add(state);
            }
            element.enabled = state.enabled;
            element.normX = state.x;
            element.normY = state.y;
            element.scale = state.scale <= 0f ? 1f : state.scale;
        }
    }

    private ConfigData.HudState defaultState(HudElement element, float w, float h) {
        HudData data = new HudData();
        float s = hudScaleFor(w, h);
        float elW = element.baseWidth(data) * s;
        float elH = element.baseHeight(data) * s;
        float pad = 12f;
        float x;
        float y;
        switch (element.id) {
            case "watermark" -> {
                x = pad;
                y = pad;
            }
            case "potions" -> {
                x = w - pad - elW;
                y = pad;
            }
            case "keystrokes" -> {
                x = pad;
                y = h - pad - elH;
            }
            case "cps" -> {
                x = pad + 104f * s + 6f;
                y = h - pad - elH;
            }
            case "coords" -> {
                x = w - pad - elW;
                y = h - pad - elH;
            }
            case "armor" -> {
                x = w - pad - elW;
                y = h - pad - 69f * s - 6f - elH;
            }
            default -> {
                x = pad;
                y = pad;
            }
        }
        return new ConfigData.HudState(element.id, element.enabled,
                clamp01(x / Math.max(1f, w - elW)),
                clamp01(y / Math.max(1f, h - elH)), element.scale);
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : (value > 1f ? 1f : value);
    }

    /**
     * Widgets keep their designed proportions on a normal window and shrink
     * together on small ones (phones, a low GUI scale) instead of colliding.
     */
    private static float hudScaleFor(float width, float height) {
        float fit = Math.min(width / 880f, height / 500f);
        return Math.max(0.6f, Math.min(1f, fit));
    }

    private static void applyScale(float width, float height) {
        HudElement.setUiScale(hudScaleFor(width, height));
    }

    public void store(ConfigData config) {
        for (HudElement element : elements) {
            ConfigData.HudState state = config.hud(element.id);
            if (state == null) {
                state = new ConfigData.HudState(element.id, element.enabled, element.normX, element.normY, element.scale);
                config.hud.add(state);
            }
            state.enabled = element.enabled;
            state.x = element.normX;
            state.y = element.normY;
            state.scale = element.scale;
        }
    }

    public void render(Render2D r, HudData data, float screenWidth, float screenHeight) {
        applyScale(screenWidth, screenHeight);
        for (HudElement element : elements) {
            if (!element.enabled) {
                continue;
            }
            float x = element.xOnScreen(screenWidth, data);
            float y = element.yOnScreen(screenHeight, data);
            element.drawAt(r, data, x, y);
        }
    }

    public void renderEditOverlay(Render2D r, HudData data, float screenWidth, float screenHeight) {
        applyScale(screenWidth, screenHeight);
        for (HudElement element : elements) {
            if (!element.enabled) {
                continue;
            }
            float x = element.xOnScreen(screenWidth, data);
            float y = element.yOnScreen(screenHeight, data);
            float w = element.width(data);
            float h = element.height(data);
            float pad = 4f;

            r.roundRect(x - pad, y - pad, x + w + pad, y + h + pad, 8f, Theme.accentSoft(0.045f));
            r.roundRectStroke(x - pad, y - pad, x + w + pad, y + h + pad, 8f, 1f, Theme.accentSoft(0.35f));

            float c = 9f;
            int accent = Theme.accentSoft(0.9f);
            // corner brackets
            r.line(x - pad, y - pad, x - pad + c, y - pad, 1.6f, accent);
            r.line(x - pad, y - pad, x - pad, y - pad + c, 1.6f, accent);
            r.line(x + w + pad - c, y - pad, x + w + pad, y - pad, 1.6f, accent);
            r.line(x + w + pad, y - pad, x + w + pad, y - pad + c, 1.6f, accent);
            r.line(x - pad, y + h + pad - c, x - pad, y + h + pad, 1.6f, accent);
            r.line(x - pad, y + h + pad, x - pad + c, y + h + pad, 1.6f, accent);
            r.line(x + w + pad - c, y + h + pad, x + w + pad, y + h + pad, 1.6f, accent);
            r.line(x + w + pad, y + h + pad - c, x + w + pad, y + h + pad, 1.6f, accent);

            String label = element.name.toUpperCase();
            float labelW = r.trackedWidth(label, Fonts.medium(6.5f), 0.9f) + 12f;
            r.roundRect(x - pad, y - pad - 15f, x - pad + labelW, y - pad - 4f, 3.5f, Theme.accentSoft(0.92f));
            r.textTracked(label, x - pad + 6f, y - pad - 7.5f, Fonts.medium(6.5f), Theme.TEXT_ON_ACCENT, 0.9f);

            // resize handle
            r.circle(x + w + pad, y + h + pad, 5.5f, Theme.accentSoft(0.95f));
            r.circle(x + w + pad, y + h + pad, 2.2f, 0x401A1206);
        }
    }

    public HudElement at(float mouseX, float mouseY, HudData data, float screenWidth, float screenHeight, boolean handleOnly) {
        applyScale(screenWidth, screenHeight);
        // Reverse iteration means the visually topmost element wins.
        for (int i = elements.size() - 1; i >= 0; i--) {
            HudElement element = elements.get(i);
            if (!element.enabled) {
                continue;
            }
            float x = element.xOnScreen(screenWidth, data);
            float y = element.yOnScreen(screenHeight, data);
            float w = element.width(data);
            float h = element.height(data);
            if (handleOnly) {
                float dx = mouseX - (x + w);
                float dy = mouseY - (y + h);
                if (dx * dx + dy * dy <= 12f * 12f) {
                    return element;
                }
            } else if (mouseX >= x - 4f && mouseX <= x + w + 4f && mouseY >= y - 4f && mouseY <= y + h + 4f) {
                return element;
            }
        }
        return null;
    }

    public void drag(HudElement element, float mouseX, float mouseY, float grabX, float grabY,
                     HudData data, float screenWidth, float screenHeight) {
        applyScale(screenWidth, screenHeight);
        float elW = element.width(data);
        float elH = element.height(data);
        float usableW = Math.max(1f, screenWidth - elW);
        float usableH = Math.max(1f, screenHeight - elH);
        element.normX = clamp01((mouseX - grabX) / usableW);
        element.normY = clamp01((mouseY - grabY) / usableH);
    }

    public void resize(HudElement element, float delta) {
        element.scale = Math.max(0.65f, Math.min(1.75f, element.scale + delta));
    }

    public void reset(HudElement element, float screenWidth, float screenHeight, ConfigData config) {
        applyScale(screenWidth, screenHeight);
        ConfigData.HudState state = defaultState(element, screenWidth, screenHeight);
        element.normX = state.x;
        element.normY = state.y;
        element.scale = 1f;
    }

    public void drawEditorChrome(Render2D r, float screenWidth, float screenHeight, float micros, int fps) {
        r.rect(0f, 0f, screenWidth, screenHeight, 0x6607080A);
        // dot grid
        int dot = 0x14FFFFFF;
        for (float x = 20f; x < screenWidth; x += 32f) {
            for (float y = 20f; y < screenHeight; y += 32f) {
                r.circle(x, y, 0.8f, dot);
            }
        }

        r.radialGlow(screenWidth * 0.5f, 0f, screenHeight * 0.7f, Theme.accentSoft(0.05f), Theme.accentSoft(0f));

        float c = Math.max(0.62f, Math.min(1f, Math.min(screenWidth / 470f, screenHeight / 300f)));
        float perfW = 214f * c;
        float perfH = 32f * c;
        float perfX = (screenWidth - perfW) * 0.5f;
        r.glass(perfX, 10f * c, perfX + perfW, 10f * c + perfH, 9f * c, 0x66000000, 10f);
        float perfY = 10f * c + perfH * 0.5f;
        r.circle(perfX + 12f * c, perfY, 3f * c, Theme.AMBER);
        r.textTracked("HUD RENDER", perfX + 20f * c, perfY + 3f * c, Fonts.medium(6.2f * c), Theme.TEXT_MUTED, 1f);
        r.textCenterY(String.format(java.util.Locale.ROOT, "%.2f ms", micros), perfX + 82f * c, perfY,
                Fonts.semibold(10f * c), micros < 1f ? Theme.GREEN : Theme.AMBER);
        r.line(perfX + 138f * c, perfY - 8f * c, perfX + 138f * c, perfY + 8f * c, 1f, 0x18FFFFFF);
        r.textCenterYRight(fps + " FPS", perfX + perfW - 10f * c, perfY, Fonts.medium(8f * c), Theme.TEXT_SOFT);

        float panelW = Math.min(430f * c, screenWidth - 20f);
        float panelH = 32f * c;
        float x = (screenWidth - panelW) * 0.5f;
        float y = screenHeight - panelH - 12f * c;
        r.glass(x, y, x + panelW, y + panelH, 10f * c, 0x66000000, 10f);
        r.accentEdge(x, y, x + panelW, y + panelH, 10f * c);
        float mid = y + panelH * 0.5f;
        float cursor = x + 24f * c;
        r.circle(x + 13f * c, mid, 3f * c, Theme.AMBER);
        r.textCenterY("Drag to move", cursor, mid, Fonts.medium(8.2f * c), Theme.TEXT_SOFT);
        cursor += r.width("Drag to move", Fonts.medium(8.2f * c)) + 12f * c;
        r.textCenterY("Scroll to resize", cursor, mid, Fonts.medium(8.2f * c), Theme.TEXT_SOFT);
        cursor += r.width("Scroll to resize", Fonts.medium(8.2f * c)) + 12f * c;
        if (cursor + r.width("Right click to reset", Fonts.medium(8.2f * c)) < x + panelW - 60f * c) {
            r.textCenterY("Right click to reset", cursor, mid, Fonts.medium(8.2f * c), Theme.TEXT_SOFT);
        }
        r.textCenterY("H to close", x + panelW - 12f * c - r.width("H to close", Fonts.medium(8.2f * c)),
                mid, Fonts.medium(8.2f * c), Theme.AMBER);
    }
}
