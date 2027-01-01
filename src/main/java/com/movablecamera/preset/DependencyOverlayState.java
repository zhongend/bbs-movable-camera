package com.movablecamera.preset;

/**
 * Pure UI/proceed decision logic for the dependency report overlay, shared by the client overlay
 * and headless tests.
 *
 * <ul>
 *   <li>A — {@code report.ok()} (no issues): normal continue is allowed.</li>
 *   <li>B — only ignorable resource issues (no structural/binding issues): proceeding requires the
 *       user's explicit confirmation button ("Apply anyway").</li>
 *   <li>C — structural or binding issues: forcing proceed is forbidden.</li>
 * </ul>
 */
public final class DependencyOverlayState
{
    public enum Mode
    {
        /** Dependency check opened manually (no continue callback): close only. */
        CHECK_ONLY,
        /** State A: no issues, normal continue button. */
        CONTINUE_OK,
        /** State B: only ignorable resource issues, explicit confirm-to-continue button. */
        CONFIRM_PROCEED,
        /** State C: structural or binding errors, proceed forbidden. */
        BLOCKED
    }

    private DependencyOverlayState()
    {}

    public static Mode modeFor(PresetDependencies.Report report, boolean hasProceedCallback)
    {
        if (!hasProceedCallback)
        {
            return Mode.CHECK_ONLY;
        }

        if (report == null || report.hasBlockingIssues() || !report.allowProceed())
        {
            return Mode.BLOCKED;
        }

        return report.ok() ? Mode.CONTINUE_OK : Mode.CONFIRM_PROCEED;
    }

    public static boolean showProceedButton(PresetDependencies.Report report, boolean hasProceedCallback)
    {
        Mode mode = modeFor(report, hasProceedCallback);

        return mode == Mode.CONTINUE_OK || mode == Mode.CONFIRM_PROCEED;
    }

    public static boolean showBlockedHint(PresetDependencies.Report report, boolean hasProceedCallback)
    {
        return modeFor(report, hasProceedCallback) == Mode.BLOCKED;
    }

    /**
     * Single-shot proceed latch: guarantees the proceed callback can fire at most once per overlay
     * and only while the latest report still allows proceeding.
     */
    public static final class ProceedGate
    {
        private boolean invoked;

        public boolean isInvoked()
        {
            return this.invoked;
        }

        public boolean tryInvoke(PresetDependencies.Report report)
        {
            if (this.invoked || report == null || !report.allowProceed() || report.hasBlockingIssues())
            {
                return false;
            }

            this.invoked = true;

            return true;
        }

        public void reset()
        {
            this.invoked = false;
        }
    }
}
