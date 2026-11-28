package org.zeronura.nulzs.studio;

import org.junit.jupiter.api.Test;
import org.zeronura.nulzs.core.UpdateChecker.CheckResult;
import org.zeronura.nulzs.core.UpdateChecker.ReleaseInfo;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class StudioUpdateChecksTest {
    private final StudioUpdateChecks checks = new StudioUpdateChecks();

    @Test
    void pollsOnStartupAndEveryHalfHourWithoutOverlappingOrCatchingUpMissedChecks() {
        long interval = Duration.ofMinutes(30).toNanos();
        assertFalse(checks.begin(0, false));
        checks.startPolling(0);
        assertTrue(checks.begin(0, false));
        assertFalse(checks.begin(interval, false));
        assertFalse(checks.finish(new CheckResult(null, null, "offline")));
        assertTrue(checks.begin(5 * interval, false));
        checks.finish(new CheckResult(null, null, null));
        assertFalse(checks.begin(6 * interval - 1, false));
        assertTrue(checks.begin(6 * interval, false));
    }

    @Test
    void manualCheckCanJoinAnAutomaticCheckOrRunWithPollingDisabled() {
        assertTrue(checks.begin(0, true));
        assertTrue(checks.finish(new CheckResult(null, null, null)));
        checks.startPolling(1);
        assertTrue(checks.begin(1, false));
        assertFalse(checks.begin(2, true));
        assertTrue(checks.finish(new CheckResult(null, null, null)));
        assertFalse(checks.begin(3, false));
    }

    @Test
    void dismissalSurvivesOtherChecksButANewerReleaseCanNotify() {
        ReleaseInfo first = release("1.0.0");
        ReleaseInfo next = release("1.0.1");
        checks.finish(new CheckResult(first, first, null));
        assertSame(first, checks.notice());
        checks.finish(new CheckResult(null, null, "offline"));
        assertSame(first, checks.notice());
        checks.dismiss(first);
        assertNull(checks.notice());
        checks.finish(new CheckResult(first, first, null));
        assertNull(checks.notice());
        checks.finish(new CheckResult(next, next, null));
        assertSame(next, checks.notice());
        checks.finish(new CheckResult(null, next, null));
        assertNull(checks.notice());
    }

    private static ReleaseInfo release(String version) {
        return new ReleaseInfo("v" + version, version, "", "", "", null, null, null, null, null, null, null);
    }
}
