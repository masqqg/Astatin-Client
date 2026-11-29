package dev.astatin.title;

import dev.astatin.animation.Anim;
import dev.astatin.menu.Frame;
import dev.astatin.render.Icons;
import dev.astatin.render.Render2D;
import dev.astatin.render.SamplingMode;
import dev.astatin.theme.Fonts;
import dev.astatin.theme.Theme;

import java.util.HashMap;
import java.util.Map;

/** The custom title screen: branded, quiet and fully drawn with Skija. */
public final class TitleRenderer {
    public static final String[] BUTTONS = {"Singleplayer", "Multiplayer", "Settings", "Quit"};
    private static final Icons.Glyph[] ICONS = {
            Icons.Glyph.HUD, Icons.Glyph.SPEED, Icons.Glyph.SLIDERS, Icons.Glyph.CLOSE
    };

    private final Map<String, Anim> hovers = new HashMap<>();
    private final Anim open = new Anim(0f, 300f, 32f);

    /** Everything on this screen is laid out from this one scale. */
    private static float scale(float width, float height) {
        float s = Math.min(width / 760f, height / 430f);
        return Math.max(0.55f, Math.min(1.12f, s));
    }

    public Frame button(int index, float width, float height) {
        float s = scale(width, height);
        float buttonW = Math.min(300f * s, width * 0.46f);
        float buttonH = 42f * s;
        float gap = 8f * s;
        float total = BUTTONS.length * buttonH + (BUTTONS.length - 1) * gap;
        float x = width - 44f * s - buttonW;
        float y = height * 0.5f - total * 0.5f + index * (buttonH + gap);
        return new Frame(x, y, buttonW, buttonH);
    }

    public void update(TitleState state, float width, float height) {
        open.target(1f);
        for (int i = 0; i < BUTTONS.length; i++) {
            boolean hover = button(i, width, height).contains(state.mouseX, state.mouseY);
            anim("btn." + i).target(hover ? 1f : 0f);
        }
        float dt = Math.max(0f, Math.min(0.05f, state.dt));
        open.update(dt);
        for (Anim anim : hovers.values()) {
            anim.update(dt);
        }
    }

    public void snap(TitleState state, float width, float height) {
        open.snap(1f);
        for (int i = 0; i < BUTTONS.length; i++) {
            anim("btn." + i).snap(button(i, width, height).contains(state.mouseX, state.mouseY) ? 1f : 0f);
        }
    }

    private Anim anim(String key) {
        return hovers.computeIfAbsent(key, ignored -> new Anim(0f, 320f, 30f));
    }

    public void render(Render2D r, TitleState state) {
        float w = r.width();
        float h = r.height();
        float s = scale(w, h);
        float progress = open.get();
        if (progress <= 0.002f) {
            return;
        }

        // The shared menu artwork, resampled once with Mitchell filtering and
        // never scaled up beyond what the screen needs.
        r.rect(0f, 0f, w, h, 0xFF06070A);
        r.imageCover("/assets/astatin/textures/gui/menu.jpg", 0f, 0f, w, h, SamplingMode.MITCHELL);

        // legibility gradients
        r.gradientRectHorizontal(0f, 0f, w, h, 0f, 0xE607080A, 0x3307080A);
        r.gradientRect(0f, h * 0.55f, w, h, 0f, 0x0007080A, 0xCC07080A);
        r.radialGlow(w * 0.78f, h * 0.18f, h * 0.85f, Theme.accentSoft(0.10f), Theme.accentSoft(0f));

        for (int i = 0; i < 12; i++) {
            float y = h - ((state.time * (6f + i % 4 * 2f) + i * 73f) % (h + 60f)) + 30f;
            float x = (float) ((Math.sin(i * 41.7f) * 0.5f + 0.5f) * w)
                    + (float) Math.sin(state.time * 0.4f + i) * 8f;
            r.circle(x, y, i % 4 == 0 ? 1.5f : 0.9f,
                    Theme.accentSoft(0.10f + 0.15f * (float) Math.abs(Math.sin(state.time + i))));
        }

        // brand block, anchored to the left edge
        float left = 40f * s;
        float logoTop = h * 0.21f;
        float logoH = 96f * s;
        float logoW = 156f * s;
        r.imageFit("/assets/astatin/textures/gui/logo.png", left, logoTop, left + logoW, logoTop + logoH);
        float titleY = logoTop + logoH + 30f * s;
        r.textTracked("ASTATIN", left + 2f, titleY, Fonts.bold(32f * s), Theme.TEXT, 2.2f * s);
        r.textTracked("A CLEANER WAY TO PLAY", left + 3f, titleY + 17f * s, Fonts.medium(7.4f * s),
                Theme.TEXT_DIM, 1.4f * s);
        r.gradientRectHorizontal(left + 3f, titleY + 26f * s, left + 3f + 108f * s, titleY + 27.5f * s, 1f,
                Theme.accentLight(0.15f), 0x00FFA23A);

        // buttons
        for (int i = 0; i < BUTTONS.length; i++) {
            drawButton(r, state, i, s);
        }

        // footer
        float footerY = h - 22f * s;
        r.line(left, footerY - 10f * s, w - left, footerY - 10f * s, 1f, 0x14FFFFFF);
        r.textTracked("ASTATIN CLIENT", left, footerY, Fonts.medium(6.2f * s), Theme.TEXT_MUTED, 1.1f);
        r.textTracked("v1.0.0", left + r.trackedWidth("ASTATIN CLIENT", Fonts.medium(6.2f * s), 1.1f) + 8f * s,
                footerY, Fonts.medium(6.2f * s), Theme.AMBER, 1.1f);
        String right = "MINECRAFT 1.21.11  ·  FABRIC";
        float rightW = r.trackedWidth(right, Fonts.medium(6.2f * s), 1.1f);
        if (w - left * 2f > rightW + 130f * s) {
            r.textTracked(right, w - left - rightW, footerY, Fonts.medium(6.2f * s), Theme.TEXT_MUTED, 1.1f);
        }
    }

    private void drawButton(Render2D r, TitleState state, int index, float s) {
        Frame frame = button(index, r.width(), r.height());
        float hover = anim("btn." + index).get();
        float x = frame.x() + 2f * hover;
        float y = frame.y();
        float right = frame.right() + 2f * hover;
        float radius = 10f * s;
        r.shadow(x + 1f, y + 3f, right - 1f, frame.bottom() + 4f, radius, 12f, 0x66000000);
        r.roundRect(x, y, right, frame.bottom(), radius, 0x18FFFFFF);
        r.roundRectStroke(x + 0.5f, y + 0.5f, right - 0.5f, frame.bottom() - 0.5f, radius, 1f,
                Theme.mix(0x20FFFFFF, Theme.accentSoft(0.45f), hover));
        if (hover > 0.01f) {
            r.roundRect(x, y, right, frame.bottom(), radius, Theme.accentSoft(0.08f * hover));
            r.roundRect(x, y + 12f * s, x + 2f, frame.bottom() - 12f * s, 1f, Theme.accentSoft(0.85f * hover));
        }
        Icons.draw(r, ICONS[index], x + 18f * s, frame.centerY(), 13f * s,
                Theme.mix(Theme.TEXT_SOFT, Theme.AMBER, hover));
        r.textCenterY(BUTTONS[index], x + 34f * s, frame.centerY() - 0.5f, Fonts.medium(10f * s),
                Theme.mix(Theme.TEXT, 0xFFFFFFFF, hover));
        Icons.draw(r, Icons.Glyph.CHEVRON_RIGHT, right - 18f * s, frame.centerY(), 8f * s,
                Theme.mix(Theme.TEXT_MUTED, Theme.AMBER, hover));
    }
}
