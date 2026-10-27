import com.fadcam.quick.ClipRange;
import com.fadcam.quick.ScheduleTime;
import com.fadcam.quick.SchedulePolicy;
import java.time.Instant;
import java.time.ZoneId;

/** Run with tools/quick-tests/run.ps1; does not require an Android device. */
public final class QuickToolsTest {
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    private static long time(String value) { return Instant.parse(value).toEpochMilli(); }
    public static void main(String[] args) {
        ZoneId shanghai = ZoneId.of("Asia/Shanghai");
        check(ScheduleTime.nextDaily(time("2026-10-26T01:00:00Z"), 10, 0, shanghai)
                == time("2026-10-26T02:00:00Z"), "later today");
        check(ScheduleTime.nextDaily(time("2026-10-26T02:00:00Z"), 10, 0, shanghai)
                == time("2026-10-27T02:00:00Z"), "equal time advances to tomorrow");
        check(ScheduleTime.nextDaily(time("2026-12-31T15:59:00Z"), 0, 0, shanghai)
                == time("2026-12-31T16:00:00Z"), "year boundary");
        ZoneId newYork = ZoneId.of("America/New_York");
        check(ScheduleTime.nextDaily(time("2026-03-07T15:00:00Z"), 9, 0, newYork)
                == time("2026-03-08T13:00:00Z"), "spring DST keeps local clock time");
        check(ScheduleTime.nextDaily(time("2026-10-31T14:00:00Z"), 9, 0, newYork)
                == time("2026-11-01T14:00:00Z"), "fall DST keeps local clock time");
        check(ClipRange.isValid(0, 10, 10), "full clip");
        check(ClipRange.isValid(1.25, 2.5, 3), "fractional seconds");
        check(!ClipRange.isValid(-1, 2, 3), "negative start");
        check(!ClipRange.isValid(2, 2, 3), "empty clip");
        check(!ClipRange.isValid(3, 2, 4), "reverse clip");
        check(!ClipRange.isValid(1, 5, 4), "past end");
        check(!ClipRange.isValid(Double.NaN, 2, 3), "NaN start");
        check(!ClipRange.isValid(0, Double.POSITIVE_INFINITY, 3), "infinite end");
        check(!ClipRange.isValid(0, 2, Double.NaN), "invalid source duration");
        check(SchedulePolicy.isDue(true, 10000, 10000), "alarm due");
        check(!SchedulePolicy.isDue(false, 10000, 10000), "cancelled alarm ignored");
        check(!SchedulePolicy.isDue(true, 20000, 10000), "replaced schedule not started early");
        check(!SchedulePolicy.isDue(true, 0, 10000), "uninitialized schedule ignored");
        check(SchedulePolicy.ownsStop("session1", "session1"), "current session stopped");
        check(!SchedulePolicy.ownsStop("old", "new"), "old alarm cannot stop new recording");
        check(!SchedulePolicy.ownsStop("", ""), "empty session ignored");
        check(!SchedulePolicy.ownsStop(null, "new"), "missing token ignored");
        System.out.println("PASS: " + assertions + " schedule and clipping assertions");
    }
}
