package net.janala.app;

import android.os.SystemClock;

/**
 * Sleep timer of the full-screen players: films and live TV stop by themselves (the page's half is sleepTimer.ts).
 *
 * How it works:
 *  1. The page hands over its choice and the time left when a player opens (NativePlayerPlugin → set).
 *  2. NextChrome draws the moon button, the menu and the countdown card, and asks the player to stop when the time is up.
 *  3. When the player closes, the page takes the rest of the time back.
 *
 * There is one for the whole app, not one per player, so it goes on through the next episode.
 * To offer other times: change CHOICES here and SLEEP_CHOICES in sleepTimer.ts.
 */
final class SleepTimer {
    /** minutes in the menu, 0 = off */
    static final int[] CHOICES = { 0, 30, 60, 90 };
    /** minutes added by "Keep playing" on the last-minute card */
    static final int MORE = 30;
    /** the card with the countdown shows this long before the end */
    static final long WARN_MS = 60_000;

    private static int minutes; // the choice that is ticked, 0 = off
    private static long endsAt; // SystemClock.elapsedRealtime: goes on in standby, never jumps

    private SleepTimer() { }

    static void set(int min) { set(min, min * 60_000L); }

    static void set(int min, long leftMs) {
        minutes = Math.max(0, min);
        endsAt = SystemClock.elapsedRealtime() + leftMs;
    }

    static int minutes() { return minutes; }
    static boolean on() { return minutes > 0; }
    static long leftMs() { return on() ? Math.max(0, endsAt - SystemClock.elapsedRealtime()) : 0; }
}
