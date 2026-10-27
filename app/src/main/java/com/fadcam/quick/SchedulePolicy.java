package com.fadcam.quick;

/** Pure guards for alarm delivery and per-recording stop ownership. */
public final class SchedulePolicy {
    private SchedulePolicy() {}
    public static boolean isDue(boolean enabled, long scheduled, long now) {
        return enabled && scheduled > 0 && scheduled <= now + 1500;
    }
    public static boolean ownsStop(String token, String active) {
        return token != null && !token.isEmpty() && token.equals(active);
    }
}
