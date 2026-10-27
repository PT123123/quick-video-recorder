package com.fadcam.quick;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** Wall-clock daily recurrence, including daylight-saving and timezone changes. */
public final class ScheduleTime {
    private ScheduleTime() {}

    public static long nextDaily(long after, int hour, int minute, ZoneId zone) {
        LocalDate date = Instant.ofEpochMilli(after).atZone(zone).toLocalDate();
        long next = date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli();
        if (next <= after) {
            next = date.plusDays(1).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli();
        }
        return next;
    }
}
