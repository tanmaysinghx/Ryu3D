package org.zeronura.nulzs.studio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StudioInterfaceScaleTest {
    @Test
    void largeWindowsAddWorkspaceWithoutGrowingTheControls() {
        assertEquals(1f, StudioScene.interfaceScale(1920, 1080, 1f, Float.NaN));
        assertEquals(1f, StudioScene.interfaceScale(3840, 2160, 1f, Float.NaN));
        assertEquals(1.6f, StudioScene.interfaceScale(3840, 2160, 2f, Float.NaN));
        assertEquals(1.6f, StudioScene.interfaceScale(2560, 1440, 2f, Float.NaN));
    }

    @Test
    void compactWindowsFitTheLayoutAndExplicitZoomWorksWhenThereIsRoom() {
        assertEquals(1024f / 1240f, StudioScene.interfaceScale(1024, 720, 1f, Float.NaN));
        assertEquals(600f / 700f, StudioScene.interfaceScale(1920, 600, 1f, Float.NaN));
        assertEquals(1.25f, StudioScene.interfaceScale(1920, 1080, 1f, 1.25f));
        assertEquals(1024f / 1240f, StudioScene.interfaceScale(1024, 720, 2f, 1.25f));
    }
}
