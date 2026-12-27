/// <reference types="vite/client" />
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { isAsleep, lendSleep, setSleep, sleepLeftS, sleepNow, whenSleep } from '../../../apps/web/src/lib/sleepTimer';

const heard = new Map<string, () => void>();
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'performance'] });
  vi.stubGlobal('window', { addEventListener: (e: string, f: () => void) => heard.set(e, f), removeEventListener: (e: string) => heard.delete(e) });
});
afterEach(() => (setSleep(0), vi.useRealTimers(), vi.unstubAllGlobals()));

it('stops what plays when the time is up, also after the next episode opened', () => {
  const first = vi.fn();
  const second = vi.fn();
  const off = whenSleep(first);
  setSleep(30);
  vi.advanceTimersByTime(20 * 60_000);
  off();
  const off2 = whenSleep(second);
  expect(sleepLeftS()).toBe(600);
  vi.advanceTimersByTime(10 * 60_000);
  off2();
  expect(first).not.toHaveBeenCalled();
  expect(second).toHaveBeenCalledTimes(1);
  expect(sleepNow().minutes).toBe(0);
  expect(isAsleep()).toBe(true);
  vi.advanceTimersByTime(1000);
  heard.get('keydown')!();
  expect(isAsleep()).toBe(false);
});

it('switched off or with nothing playing it does nothing', () => {
  const stop = vi.fn();
  const off = whenSleep(stop);
  setSleep(30);
  setSleep(0);
  vi.advanceTimersByTime(31 * 60_000);
  expect(stop).not.toHaveBeenCalled();
  off();
  setSleep(30);
  vi.advanceTimersByTime(31 * 60_000);
  expect(sleepNow().minutes).toBe(0);
  expect(isAsleep()).toBe(false);
});

it('the Android player keeps the time while it is open', () => {
  const stop = vi.fn();
  const off = whenSleep(stop);
  setSleep(30);
  const back = lendSleep();
  vi.advanceTimersByTime(40 * 60_000);
  expect(stop).not.toHaveBeenCalled(); // the player had "keep playing" pressed
  back({ minutes: 30, leftS: 1200 });
  expect(sleepLeftS()).toBe(1200);
  // an app before 0.47 reports nothing: the page's own time counts
  setSleep(60);
  const old = lendSleep();
  vi.advanceTimersByTime(10 * 60_000);
  old(undefined);
  expect(sleepLeftS()).toBe(3000);
  off();
});
