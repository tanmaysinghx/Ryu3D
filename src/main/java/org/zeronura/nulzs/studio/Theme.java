package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.graphics2d.Color;

/** The editor's colours and sizes: a dark theme in the manner of the usual engine editors. Sizes are in GUI units. */
final class Theme {

    private Theme() {
    }

    // --- Surfaces -----------------------------------------------------------------------------------------------
    static final Color WINDOW = Color.rgb(0x15181D);
    static final Color MENU_BAR = Color.rgb(0x1A1D23);
    static final Color TOOLBAR = Color.rgb(0x21252D);
    static final Color PANEL = Color.rgb(0x262A32);
    static final Color PANEL_HEADER = Color.rgb(0x1F232A);
    static final Color PANEL_ALT = Color.rgb(0x292E37);
    static final Color SECTION = Color.rgb(0x303640);
    static final Color FIELD = Color.rgb(0x191D23);
    static final Color FIELD_BORDER = Color.rgb(0x121519);
    static final Color BORDER = Color.rgb(0x121519);
    static final Color DIVIDER = Color.rgb(0x39414C);
    static final Color HOVER = Color.rgb(0x333C49);
    static final Color PRESSED = Color.rgb(0x424F60);
    static final Color POPUP = Color.rgb(0x282E37);
    static final Color POPUP_BORDER = Color.rgb(0x485261);
    static final Color VIEWPORT_2D = Color.rgb(0x2B3038);
    static final Color VIEWPORT_3D = Color.rgb(0x34383F);
    static final Color CONTROL_ACTIVE = Color.rgb(0x324661);

    // --- Accents ------------------------------------------------------------------------------------------------
    static final Color ACCENT = Color.rgb(0x9ABDFF);
    static final Color ACCENT_INK = Color.rgb(0x111D32);
    static final Color MENU_ICON = Color.rgb(0xBDC8D6);
    static final Color ACCENT_DIM = Color.rgb(0x344967);
    static final Color SELECTION = Color.rgb(0x354B68);
    static final Color SELECTION_INACTIVE = Color.rgb(0x303D4D);
    static final Color HIGHLIGHT = Color.rgb(0x98BEFF);
    static final Color PLAY = Color.rgb(0x84D8B2);
    static final Color PLAYING_TINT = Color.rgb(0x3D5A44);
    static final Color WARNING = Color.rgb(0xE8B339);
    static final Color ERROR = Color.rgb(0xF2645A);
    static final Color SUCCESS = Color.rgb(0x6CCB7A);
    static final Color AXIS_X = Color.rgb(0xEC4D54);
    static final Color AXIS_Y = Color.rgb(0x7BCB4A);
    static final Color AXIS_Z = Color.rgb(0x3F8CF5);
    static final Color REFERENCE_WIRE = Color.rgb(0x6EA8FF);
    static final Color SIGNAL_WIRE = Color.rgb(0xF29B38);
    static final Color PARENT_WIRE = Color.rgb(0x7A7E87);

    // --- Text ---------------------------------------------------------------------------------------------------
    static final Color TEXT = Color.rgb(0xDDDFE4);
    static final Color TEXT_BRIGHT = Color.rgb(0xF4F5F7);
    static final Color TEXT_MUTED = Color.rgb(0xA5AEBA);
    static final Color TEXT_DISABLED = Color.rgb(0x7B8694);

    // --- Sizes --------------------------------------------------------------------------------------------------
    /** Body text: a capital is 7 times this tall. */
    static final float TEXT_SCALE = 1.62f;
    static final float SMALL_SCALE = 1.42f;
    static final float HEADING_SCALE = 1.72f;
    static final float CODE_SCALE = 1.6f;
    static final float ICON_SIZE = 18f;
    static final float SMALL_ICON_SIZE = 13f;
    static final float CONTROL_SIZE = 26f;

    static final float MENU_BAR_HEIGHT = 28f;
    static final float TOOLBAR_HEIGHT = 34f;
    static final float TAB_HEIGHT = 30f;
    static final float STATUS_HEIGHT = 24f;
    static final float ROW = 24f;
    static final float FIELD_HEIGHT = 22f;
    static final float PAD = 8f;
    static final float RADIUS = 4f;
    static final float SPLITTER = 5f;
}
