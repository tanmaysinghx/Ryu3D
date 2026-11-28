package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.graphics2d.Color;
import org.zeronura.nulzs.ui.Rect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Menus: the editor's menu bar dropdowns, and the context menus opened with a right click. A menu is a list of items —
 * commands, separators, and submenus — drawn as a popup.
 */
final class Menu {

    private Menu() {
    }

    sealed interface Item permits Command, Separator, Sub {
    }

    /** A line between groups of items. */
    record Separator() implements Item {
    }

    static final Separator SEPARATOR = new Separator();

    /** An item that opens another menu beside it. */
    record Sub(Icon icon, String label, Supplier<List<Item>> items) implements Item {
    }

    /**
     * Something the editor can do, with how it shows in a menu and the key that does it from anywhere. The same command
     * sits in the menu and answers the shortcut, so the two can't disagree.
     */
    static final class Command implements Item {
        final Icon icon;
        final String label;
        final int key;
        final boolean ctrl;
        final boolean shift;
        final Runnable run;
        BooleanSupplier enabled = () -> true;
        BooleanSupplier checked;
        /** Whether the shortcut works while a field is being typed in; only Ctrl ones should. */
        boolean whileTyping;

        Command(Icon icon, String label, Runnable run) {
            this(icon, label, -1, false, false, run);
        }

        Command(Icon icon, String label, int key, boolean ctrl, boolean shift, Runnable run) {
            this.icon = icon;
            this.label = label;
            this.key = key;
            this.ctrl = ctrl;
            this.shift = shift;
            this.run = run;
        }

        Command enabledWhen(BooleanSupplier condition) {
            this.enabled = condition;
            return this;
        }

        Command checkedWhen(BooleanSupplier condition) {
            this.checked = condition;
            return this;
        }

        Command whileTyping() {
            this.whileTyping = true;
            return this;
        }

        /** The shortcut as shown beside the item: "Ctrl+Shift+S". */
        String keys() {
            if (key < 0) {
                return "";
            }
            String name = keyName(key);
            return (ctrl ? "Ctrl+" : "") + (shift ? "Shift+" : "") + name;
        }
    }

    static String keyName(int key) {
        return switch (key) {
            case org.zeronura.nulzs.input.Key.DELETE -> "Del";
            case org.zeronura.nulzs.input.Key.ESCAPE -> "Esc";
            case org.zeronura.nulzs.input.Key.ENTER -> "Enter";
            case org.zeronura.nulzs.input.Key.SPACE -> "Space";
            case org.zeronura.nulzs.input.Key.TAB -> "Tab";
            case org.zeronura.nulzs.input.Key.SLASH -> "/";
            case org.zeronura.nulzs.input.Key.EQUAL -> "=";
            case org.zeronura.nulzs.input.Key.MINUS -> "-";
            default -> {
                if (key >= org.zeronura.nulzs.input.Key.F1 && key <= org.zeronura.nulzs.input.Key.F12) {
                    yield "F" + (key - org.zeronura.nulzs.input.Key.F1 + 1);
                }
                String name = org.lwjgl.glfw.GLFW.glfwGetKeyName(key, 0);
                yield name == null ? "?" : name.toUpperCase(java.util.Locale.ROOT);
            }
        };
    }

    // --- Drawing ----------------------------------------------------------------------------------------------

    private static final float ITEM_HEIGHT = 26f;
    private static final float SEPARATOR_HEIGHT = 9f;
    private static final float INSET = 4f;
    private static final float LABEL_X = 33f;
    private static final float TRAILING = 25f;

    /** Opens a menu as a popup at (x, y). */
    static void open(Ui ui, String id, float x, float y, Supplier<List<Item>> items) {
        open(ui, id, x, y, 0f, items);
    }

    private static void open(Ui ui, String id, float x, float y, float parentLeft, Supplier<List<Item>> items) {
        ui.setScroll(id, 0f);
        ui.openPopup(id, x, y, (u, px, py) -> draw(u, id, px, py, parentLeft, items.get()));
    }

    /** Opens a context menu at the pointer. */
    static void openAtPointer(Ui ui, String id, List<Item> items) {
        List<Item> fixed = List.copyOf(items);
        open(ui, id, ui.mouseX() + 2f, ui.mouseY() + 2f, () -> fixed);
    }

    private static Rect draw(Ui ui, String id, float x, float y, float parentLeft, List<Item> items) {
        float labelWidth = 120f;
        float keysWidth = 0f;
        for (Item item : items) {
            if (item instanceof Command command) {
                labelWidth = Math.max(labelWidth, ui.width(command.label));
                keysWidth = Math.max(keysWidth, ui.width(command.keys(), Theme.SMALL_SCALE));
            } else if (item instanceof Sub sub) {
                labelWidth = Math.max(labelWidth, ui.width(sub.label()));
            }
        }
        float keysSpace = keysWidth > 0f ? keysWidth + 18f : 0f;
        float content = 0f;
        for (Item item : items) {
            content += item instanceof Separator ? SEPARATOR_HEIGHT : ITEM_HEIGHT;
        }
        float height = Math.min(content + 2f * INSET, Math.max(0f, ui.gui.height() - 4f));
        boolean scrolls = content + 2f * INSET > height;
        float width = Math.min(2f * INSET + LABEL_X + labelWidth + keysSpace + TRAILING + (scrolls ? 12f : 0f),
                Math.max(0f, ui.gui.width() - 4f));
        if (x + width > ui.gui.width() - 2f && parentLeft - width >= 2f) {
            x = parentLeft - width;
        }
        Rect box = ui.popupBox(x, y, width, height);
        Rect view = new Rect(box.x() + INSET, box.y() + INSET, box.width() - 2f * INSET, box.height() - 2f * INSET);
        float scroll = scrolls ? ui.beginScroll(id, view, content) : 0f;
        try {
            return drawRows(ui, id, box, view, items, keysSpace, scroll, scrolls) ? box : null;
        } finally {
            if (scrolls) {
                ui.endScroll(id, view, content);
            }
        }
    }

    private static boolean drawRows(Ui ui, String id, Rect box, Rect view, List<Item> items, float keysSpace,
                                    float scroll, boolean scrolls) {
        float rowY = view.y() - scroll;
        float rowWidth = view.width() - (scrolls ? 12f : 0f);
        float labelWidth = rowWidth - LABEL_X - TRAILING - keysSpace;
        for (Item item : items) {
            float height = item instanceof Separator ? SEPARATOR_HEIGHT : ITEM_HEIGHT;
            Rect row = new Rect(view.x(), rowY, rowWidth, height);
            rowY += height;
            if (rowY <= view.y() || row.y() >= view.y() + view.height()) {
                continue;
            }
            if (item instanceof Separator) {
                ui.hline(row.x() + 5f, row.centerY(), row.width() - 10f, Theme.DIVIDER);
                continue;
            }
            boolean hover = ui.hover(row);
            float right = row.x() + row.width();
            if (item instanceof Command command) {
                boolean enabled = command.enabled.getAsBoolean();
                boolean checked = command.checked != null && command.checked.getAsBoolean();
                if (hover && enabled) {
                    highlight(ui, row);
                    ui.closePopupsUnder(id);
                }
                drawIcon(ui, command.icon, row, enabled ? (hover ? Theme.TEXT_BRIGHT : Theme.MENU_ICON) : Theme.TEXT_DISABLED);
                ui.textIn(ui.fit(command.label, labelWidth), row, row.x() + LABEL_X,
                        enabled ? (hover ? Theme.TEXT_BRIGHT : Theme.TEXT) : Theme.TEXT_DISABLED);
                if (checked) {
                    Icon.CHECK.drawInRow(ui, right - 20f, row, Theme.SMALL_ICON_SIZE,
                            enabled ? Theme.ACCENT : Theme.TEXT_DISABLED);
                }
                String keys = command.keys();
                if (!keys.isEmpty()) {
                    ui.textRight(keys, row, right - TRAILING, Theme.SMALL_SCALE,
                            enabled ? Theme.TEXT_MUTED : Theme.TEXT_DISABLED);
                }
                if (enabled && ui.clicked(id + ":" + command.label, row)) {
                    ui.closePopups();
                    command.run.run();
                    return false;
                }
            } else if (item instanceof Sub sub) {
                String childId = id + "/" + sub.label();
                boolean open = ui.popupOpen(childId);
                if (hover || open) {
                    highlight(ui, row);
                }
                drawIcon(ui, sub.icon(), row, hover || open ? Theme.TEXT_BRIGHT : Theme.MENU_ICON);
                ui.textIn(ui.fit(sub.label(), rowWidth - LABEL_X - TRAILING), row, row.x() + LABEL_X, Theme.TEXT);
                Icon.CHEVRON_RIGHT.drawInRow(ui, right - 20f, row, Theme.SMALL_ICON_SIZE,
                        hover || open ? Theme.TEXT_BRIGHT : Theme.TEXT_MUTED);
                if (hover && !open) {
                    ui.closePopupsUnder(id);
                    open(ui, childId, box.x() + box.width() - INSET, Math.max(view.y(), row.y()) - INSET,
                            box.x() + INSET, sub.items());
                }
            }
        }
        return true;
    }

    private static void highlight(Ui ui, Rect row) {
        ui.gui.rounded(row, Theme.RADIUS, Theme.HOVER);
        ui.gui.rounded(new Rect(row.x() + 2f, row.y() + 6f, 2f, row.height() - 12f), 1f, Theme.ACCENT);
    }

    private static void drawIcon(Ui ui, Icon icon, Rect row, Color color) {
        icon.drawInRow(ui, row.x() + 8f, row, color);
    }

    /** The commands in some menu items and their submenus, for answering shortcuts. */
    static List<Command> commands(List<Item> items) {
        List<Command> out = new ArrayList<>();
        for (Item item : items) {
            if (item instanceof Command command) {
                out.add(command);
            } else if (item instanceof Sub sub) {
                out.addAll(commands(sub.items().get()));
            }
        }
        return out;
    }
}
