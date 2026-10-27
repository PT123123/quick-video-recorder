package com.fadcam.quick;

/** Validation shared by the editor and export worker. Times are in seconds. */
public final class ClipRange {
    private ClipRange() {}
    public static boolean isValid(double start, double end, double duration) {
        return Double.isFinite(start) && Double.isFinite(end) && Double.isFinite(duration)
                && start >= 0 && end > start && end <= duration + 0.001;
    }
}
