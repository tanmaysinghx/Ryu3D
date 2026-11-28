package org.zeronura.nulzs.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EngineVersionTest {

    @Test
    void embedsProjectVersionFromFilteredResource() {
        String current = EngineVersion.current();
        assertFalse(current.isBlank());
        assertNotEquals("${project.version}", current);
    }

    @Test
    void comparesSemanticVersionsAndSnapshots() {
        assertTrue(EngineVersion.isNewer("v0.2.0", "0.1.0"));
        assertTrue(EngineVersion.isNewer("0.1.1", "v0.1.0"));
        assertTrue(EngineVersion.isNewer("1.0.0", "0.9.9"));
        assertTrue(EngineVersion.isNewer("0.1.0", "0.1.0-SNAPSHOT"));
        assertFalse(EngineVersion.isNewer("v0.1.0", "0.1.0"));
        assertFalse(EngineVersion.isNewer("0.1.0-SNAPSHOT", "0.1.0"));
        assertEquals(0, EngineVersion.compare("v0.1.0", "0.1.0"));
    }
}
