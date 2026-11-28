package org.zeronura.nulzs.studio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeveloperTrayTest {
    @Test
    void performanceRateDropsAnOldStallWhenTheHistoryWraps() {
        PerformanceTray tray = new PerformanceTray();
        long now = 1_000_000L;
        tray.frame(now);
        tray.frame(now += 500_000_000L);
        for (int i = 0; i < 120; i++) {
            now += 20_000_000L;
            tray.frame(now);
        }
        assertEquals("50 FPS", tray.rateLabel());
    }

    @Test
    void diagnosticCountersDescribeOnlyEntriesStillInTheConsole() {
        ConsoleLog log = new ConsoleLog();
        log.warn("Old warning");
        log.error("Old error");
        for (int i = 0; i < 6000; i++) log.info("Build output");
        log.error("Current error");
        assertEquals(0, log.warnings());
        assertEquals(1, log.errors());
        log.clear();
        assertEquals(0, log.errors());
    }
}
