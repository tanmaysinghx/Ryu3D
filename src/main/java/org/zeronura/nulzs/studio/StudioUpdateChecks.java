package org.zeronura.nulzs.studio;

import org.zeronura.nulzs.core.UpdateChecker.CheckResult;
import org.zeronura.nulzs.core.UpdateChecker.ReleaseInfo;

import java.time.Duration;

/** Update polling and notice state for one open Studio window. Accessed on the editor thread. */
final class StudioUpdateChecks {
    private static final long INTERVAL = Duration.ofMinutes(30).toNanos();

    private boolean polling;
    private long nextCheck;
    private boolean checking;
    private boolean manualRequested;
    private String dismissedVersion;
    private ReleaseInfo notice;

    void startPolling(long now) {
        polling = true;
        nextCheck = now;
    }

    boolean begin(long now, boolean manual) {
        manualRequested |= manual;
        if (checking || (!manual && (!polling || now - nextCheck < 0))) return false;
        checking = true;
        nextCheck = now + INTERVAL;
        return true;
    }

    /** A manual request made during a background check gets the same result. */
    boolean finish(CheckResult result) {
        checking = false;
        if (result.error() == null) {
            ReleaseInfo update = result.updateAvailable();
            notice = update != null && !update.version().equals(dismissedVersion) ? update : null;
        }
        boolean showDialog = manualRequested;
        manualRequested = false;
        return showDialog;
    }

    ReleaseInfo notice() {
        return notice;
    }

    void dismiss(ReleaseInfo release) {
        dismissedVersion = release.version();
        if (notice != null && notice.version().equals(dismissedVersion)) notice = null;
    }
}
