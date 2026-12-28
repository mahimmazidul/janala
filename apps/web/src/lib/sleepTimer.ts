/**
 * স্লিপ টাইমার: বাছা মিনিট পরে ভিডিও নিজে বন্ধ হয়। মিনিট বদলাতে SLEEP_CHOICES।
 *
 * Sleep timer: films and live TV stop by themselves after a while.
 *
 * How it works:
 *  1. The viewer picks 30, 60 or 90 minutes in the player → setSleep().
 *  2. Every player that is open says how it can be stopped → whenSleep(stop).
 *  3. In the last minute SleepCard (features/playback/presentation/SleepTimer.tsx) shows a countdown with "Keep playing".
 *  4. When the time is up, all those stop functions run. The app then stays quiet (no music, no trailer) until
 *     somebody touches it → isAsleep().
 *
 * There is one timer for the whole app, so it goes on through the next episode and other channels.
 * It is not saved: a new start of the app has no timer.
 * On Android the full-screen player is a separate screen and keeps the time while it is open (SleepTimer.java, lendSleep()).
 *
 * To offer other times: change SLEEP_CHOICES here, CHOICES in SleepTimer.java, and `choices` in Janala Next's sleep_timer.dart.
 */
import { useSyncExternalStore } from 'react';

/** minutes in the menu */
export const SLEEP_CHOICES = [30, 60, 90];
/** minutes added by "Keep playing" on the last-minute card */
export const SLEEP_MORE = 30;
/** the card with the countdown shows this long before the end */
export const SLEEP_WARN_S = 60;

export interface Sleep {
  /** the choice that is ticked; 0 = off */
  minutes: number;
  /** when it stops, in the time of clock() */
  endsAt: number;
}

const OFF: Sleep = { minutes: 0, endsAt: 0 };
let cur: Sleep = OFF;
let timer: ReturnType<typeof setTimeout> | undefined;
/** it stopped something and nobody has touched the app since: no music, no moving trailer */
let asleep = false;
const subs = new Set<() => void>();
const players = new Set<() => void>();

/** ms that only go forward (a TV corrects its clock some time after it was switched on) */
export const clock = () => performance.now();

const tell = () => subs.forEach((f) => f());

function set(next: Sleep) {
  clearTimeout(timer);
  cur = next;
  if (cur.minutes) timer = setTimeout(end, Math.max(0, cur.endsAt - clock()));
  tell();
}

function end() {
  if (cur.endsAt - clock() > 500) return set(cur); // the timer came early
  const stop = [...players];
  set(OFF);
  if (!stop.length) return; // nothing plays any more
  stop.forEach((f) => f());
  fellAsleep();
}

/** the timer stopped a video (the Android player says so itself) */
export function fellAsleep() {
  asleep = true;
  tell();
  const wake = () => {
    WAKE.forEach((e) => window.removeEventListener(e, wake, true));
    asleep = false;
    tell();
  };
  // not the key press that may still be on its way
  setTimeout(() => WAKE.forEach((e) => window.addEventListener(e, wake, true)), 300);
}
const WAKE = ['pointerdown', 'keydown', 'wheel', 'touchstart'];

export const isAsleep = () => asleep;
export const setSleep = (minutes: number) => set(minutes ? { minutes, endsAt: clock() + minutes * 60_000 } : OFF);
export const sleepNow = () => cur;
export const sleepLeftS = () => (cur.minutes ? Math.max(0, Math.round((cur.endsAt - clock()) / 1000)) : 0);

/** a player on screen: [stop] runs when the time is up. Returns the function that takes it off again. */
export function whenSleep(stop: () => void): () => void {
  players.add(stop);
  tell();
  return () => {
    players.delete(stop);
    tell();
  };
}
export const somethingPlays = () => players.size > 0;

/** The Android player keeps the time itself while it is open. Call the result with what it reports (undefined = an older app). */
export function lendSleep(): (back?: { minutes?: number; leftS?: number }) => void {
  const mine = cur;
  clearTimeout(timer);
  return (back) => {
    if (back?.minutes === undefined) return set(mine);
    set(back.minutes ? { minutes: back.minutes, endsAt: clock() + (back.leftS ?? 0) * 1000 } : OFF);
  };
}

export const onSleepChange = (f: () => void) => (subs.add(f), () => void subs.delete(f));
export const useSleep = () => useSyncExternalStore(onSleepChange, sleepNow);
export const useAsleep = () => useSyncExternalStore(onSleepChange, isAsleep);
export const useSomethingPlays = () => useSyncExternalStore(onSleepChange, somethingPlays);
