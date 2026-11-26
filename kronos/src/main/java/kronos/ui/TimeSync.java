package kronos.ui;

public final class TimeSync {
    private static long offsetMs;

    private TimeSync() {}

    public static void setServerTime(long serverTimeMs) {
        offsetMs = serverTimeMs - System.currentTimeMillis();
    }

    public static double syncedSeconds() {
        return (System.currentTimeMillis() + offsetMs) / 1000.0;
    }
}
