package dev.astatin.menu;

import dev.astatin.modules.Category;
import dev.astatin.modules.Module;
import dev.astatin.modules.Setting;

/**
 * All geometry for the ClickGUI lives here. The renderer and the screen both use
 * it, so what is drawn and what is clickable can never drift apart.
 *
 * Two layouts exist: a wide one with the category sidebar, and a compact one for
 * small windows or a low GUI scale, where the categories become a tab strip and
 * the panels shrink to keep everything on screen.
 */
public final class MenuLayout {
    public static final float MARGIN = 12f;
    public static final float GAP = 10f;
    public static final float HEADER = 60f;
    public static final float CARD_H = 104f;
    public static final float CARD_GAP = 10f;
    public static final float GRID_PAD = 18f;
    public static final float INSPECTOR_W = 268f;
    public static final float CATEGORY_H = 38f;
    public static final float CATEGORY_GAP = 3f;

    public final float width;
    public final float height;
    public final boolean compact;
    /** Scale applied to type, paddings and controls. */
    public final float k;
    /** The aliases below keep the wide layout readable in the renderer. */
    public final Frame sidebar;
    public final Frame bar;
    public final Frame tabs;
    public final Frame main;
    public final Frame close;
    public final Frame search;
    public final Frame edit;
    public final Frame grid;
    public final Frame inspector;
    public final Frame profile;

    public MenuLayout(float width, float height) {
        this.width = width;
        this.height = height;
        this.compact = width < 700f || height < 392f;
        if (compact) {
            this.k = 0.82f;
            float m = 8f;
            this.bar = new Frame(m, m, width - m * 2f, 30f);
            this.sidebar = bar;
            this.tabs = new Frame(m, bar.bottom() + 4f, width - m * 2f, 26f);
            this.main = new Frame(m, tabs.bottom() + 4f, width - m * 2f,
                    Math.max(40f, height - tabs.bottom() - 4f - m));
            this.close = new Frame(bar.right() - 26f, bar.y() + 3f, 23f, 24f);
            float searchW = Math.max(88f, Math.min(190f, width * 0.34f));
            this.search = new Frame(close.x() - 6f - searchW, bar.y() + 5f, searchW, 20f);
            this.edit = new Frame(0f, 0f, 0f, 0f);
            this.grid = new Frame(main.x() + 4f, main.y() + 4f, main.w() - 8f, main.h() - 8f);
            this.inspector = new Frame(main.x(), main.y(), main.w(), main.h());
            this.profile = new Frame(0f, 0f, 0f, 0f);
        } else {
            this.k = 1f;
            float sideW = 186f;
            this.bar = new Frame(MARGIN, MARGIN, width - MARGIN * 2f, 0f);
            this.sidebar = new Frame(MARGIN, MARGIN, sideW, height - MARGIN * 2f);
            float mainX = sidebar.right() + GAP;
            this.main = new Frame(mainX, MARGIN, width - mainX - MARGIN, height - MARGIN * 2f);

            float closeSize = 26f;
            this.close = new Frame(main.right() - 18f - closeSize, main.y() + 16f, closeSize, closeSize);
            float searchW = 196f;
            this.search = new Frame(close.x() - GAP - searchW, main.y() + 14f, searchW, 30f);
            this.edit = new Frame(search.x() - 8f - 92f, main.y() + 14f, 92f, 30f);
            this.tabs = new Frame(sidebar.x() + 10f, sidebar.y() + 80f, sidebar.w() - 20f, CATEGORY_H);

            this.grid = new Frame(main.x() + GRID_PAD, main.y() + 70f,
                    main.w() - GRID_PAD * 2f, main.h() - 70f - 16f);
            this.inspector = new Frame(main.right() - 12f - INSPECTOR_W, main.y() + 64f,
                    INSPECTOR_W, main.h() - 64f - 12f);
            this.profile = new Frame(sidebar.x() + 10f, sidebar.bottom() - 58f, sidebar.w() - 20f, 46f);
        }
    }

    public int columns() {
        return compact && width < 380f ? 1 : 2;
    }

    public Frame category(int index) {
        if (compact) {
            int count = Category.values().length;
            float gap = 4f;
            float w = (tabs.w() - gap * (count - 1)) / count;
            return new Frame(tabs.x() + index * (w + gap), tabs.y(), w, tabs.h());
        }
        return new Frame(sidebar.x() + 10f, sidebar.y() + 80f + index * (CATEGORY_H + CATEGORY_GAP),
                sidebar.w() - 20f, CATEGORY_H);
    }

    public Frame card(int index, int total, float scroll) {
        int columns = columns();
        int column = index % columns;
        int row = index / columns;
        float gap = compact ? 6f : CARD_GAP;
        float cardW = columns == 1 ? grid.w() : (grid.w() - gap) / 2f;
        float cardH = cardHeight();
        float x = grid.x() + column * (cardW + gap);
        float y = grid.y() + row * (cardH + gap) - scroll;
        return new Frame(x, y, cardW, cardH);
    }

    public float cardHeight() {
        return compact ? 76f : CARD_H;
    }

    public float contentHeight(int total) {
        int rows = Math.max(0, (total + columns() - 1) / columns());
        if (rows == 0) {
            return 0f;
        }
        float gap = compact ? 6f : CARD_GAP;
        return rows * cardHeight() + (rows - 1) * gap;
    }

    public float maxScroll(int total) {
        return Math.max(0f, contentHeight(total) - grid.h());
    }

    public Frame cardToggle(Frame card) {
        float toggleW = 34f * k;
        float toggleH = 18f * k;
        return new Frame(card.right() - 14f * k - toggleW, card.y() + 16f * k, toggleW, toggleH);
    }

    public Frame inspectorClose() {
        return new Frame(inspector.right() - 16f * k - 22f * k, inspector.y() + 14f * k, 22f * k, 22f * k);
    }

    public Frame inspectorToggle() {
        return new Frame(inspector.right() - 16f * k - 34f * k, inspector.y() + 57f * k, 34f * k, 18f * k);
    }

    public Frame inspectorAction() {
        return new Frame(inspector.x() + 16f * k, inspector.y() + 56f * k,
                inspector.w() - 32f * k, 30f * k);
    }

    public float settingsTop() {
        return inspector.y() + 116f * k;
    }

    /** Height of a setting row including the picker when it is open. */
    public float settingHeight(Module module, Setting setting, Setting openPicker) {
        if (setting.kind == Setting.Kind.SLIDER) {
            return 46f * k;
        }
        if (setting.kind == Setting.Kind.COLOR) {
            return 42f * k + (openPicker == setting ? 110f * k : 0f);
        }
        return 36f * k;
    }

    public Frame settingRow(Module module, int index, Setting openPicker) {
        float y = settingsTop();
        for (int i = 0; i < index && i < module.settings.size(); i++) {
            y += settingHeight(module, module.settings.get(i), openPicker);
        }
        Setting setting = module.settings.get(index);
        return new Frame(inspector.x() + 16f * k, y, inspector.w() - 32f * k,
                settingHeight(module, setting, openPicker));
    }

    public Frame sliderTrack(Frame row) {
        return new Frame(row.x(), row.y() + 27f * k, row.w(), Math.max(3f, 4f * k));
    }

    public Frame colorSwatch(Frame row) {
        return new Frame(row.right() - 22f * k, row.y() + 7f * k, 22f * k, 22f * k);
    }

    public Frame colorPicker(Frame colorRow) {
        return new Frame(colorRow.x(), colorRow.y() + 44f * k, colorRow.w(), 100f * k);
    }

    public Frame pickerSquare(Frame picker) {
        return new Frame(picker.x(), picker.y(), picker.w() - 22f * k, 74f * k);
    }

    public Frame pickerHue(Frame picker) {
        return new Frame(picker.right() - 14f * k, picker.y(), 8f * k, 74f * k);
    }

    public Frame pickerHex(Frame picker) {
        return new Frame(picker.x(), picker.y() + 82f * k, picker.w(), 14f * k);
    }
}
