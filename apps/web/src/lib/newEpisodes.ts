/**
 * নতুন পর্ব: ♥ সিরিজে নতুন পর্ব এলে হোমে দেখায়। কতক্ষণ পরপর খুঁজবে: LOOK_EVERY।
 *
 * "New episodes" on Home: a favourite (♥) series has an episode after the last one its servers had before.
 *
 * How it works:
 *  1. A few times a day the app opens the folders of the ♥ series on the viewer's own servers → lookForEpisodes().
 *  2. look() compares what is there with what was there last time. The first look only remembers.
 *  3. A later episode becomes news: Home shows the series in the "New episodes" row with a small label → newsLabel().
 *  4. Opening the series takes the news away → episodesSeen().
 *
 * Everything stays on this device; no server of Janala is asked.
 *
 * To look more or less often: LOOK_EVERY. To keep the news longer or shorter on Home: KEEP.
 * (Janala Next has the same rules in new_episodes.dart: change both.)
 */
import type { Title } from '@janala/core';
import { useSyncExternalStore } from 'react';

export interface Follow {
  /** the last look that got an answer (ms) */
  at: number;
  /** servers whose episodes are known: a server that answers for the first time brings no news */
  srv: string[];
  /** the last episode so far, see code() */
  last: number;
  /** not seen by the viewer yet: from this episode on, how many, since when */
  news?: { season: number; episode: number; n: number; at: number };
}
export interface Answer {
  server: string;
  episodes: { season: number; episode: number }[];
  /** a season's folder did not answer */
  partial?: boolean;
}

const KEY = 'janala:new-episodes';
const HOUR = 3600_000;
/** one series is looked at again after this long */
const LOOK_EVERY = 6 * HOUR;
/** nobody opened the series for this long: the news is old */
const KEEP = 14 * 24 * HOUR;
/** season and episode as one number, so that a later episode is a bigger number */
const code = (s: number, e: number) => s * 10_000 + e;

/** [prev] after the servers' [answers]. Only episodes after the last known one are news: an old season that is added later is not. */
export function look(prev: Follow | undefined, answers: Answer[], now: number): Follow {
  const known = new Set(prev?.srv);
  const before = prev?.last ?? 0;
  const fresh = new Set<number>();
  let last = before;
  for (const a of answers) {
    for (const e of a.episodes) {
      if (!(e.season > 0 && e.season < 1000 && e.episode > 0 && e.episode < 10_000)) continue; // specials, odd file names
      const c = code(e.season, e.episode);
      if (c > before && before > 0 && known.has(a.server)) fresh.add(c);
      last = Math.max(last, c);
    }
  }
  for (const a of answers) if (!a.partial && a.episodes.length) known.add(a.server);
  let news = prev?.news;
  if (fresh.size) {
    const first = Math.min(...fresh);
    news = news ? { ...news, n: news.n + fresh.size, at: now } : { season: Math.floor(first / 10_000), episode: first % 10_000, n: fresh.size, at: now };
  }
  return { at: now, srv: [...known], last, ...(news ? { news } : {}) };
}

/** titles with news, the newest first */
export const withNews = (all: Record<string, Follow>, favs: string[], now: number): string[] =>
  favs.filter((k) => all[k]?.news && now - all[k].news!.at < KEEP).sort((a, b) => all[b].news!.at - all[a].news!.at);

/** whose turn it is: never looked at first, then the longest ago */
export const due = (all: Record<string, Follow>, favs: string[], now: number): string[] =>
  favs.filter((k) => !all[k] || now - all[k].at >= LOOK_EVERY || all[k].at > now).sort((a, b) => (all[a]?.at ?? 0) - (all[b]?.at ?? 0));

export function newsLabel(f: Follow | undefined, bn: boolean): string | undefined {
  const x = f?.news;
  if (!x) return undefined;
  if (x.n === 1) return bn ? `নতুন S${x.season} E${x.episode}` : `New S${x.season} E${x.episode}`;
  return bn ? `${String(x.n).replace(/\d/g, (d) => '০১২৩৪৫৬৭৮৯'[+d])}টা নতুন পর্ব` : `${x.n} new episodes`;
}

// ── kept on this device ──
let all: Record<string, Follow> = read();
const subs = new Set<() => void>();
function read(): Record<string, Follow> {
  try {
    const v = JSON.parse(localStorage.getItem(KEY) || '{}');
    return v && typeof v === 'object' ? v : {};
  } catch {
    return {};
  }
}
function save(next: Record<string, Follow>) {
  all = next;
  try {
    localStorage.setItem(KEY, JSON.stringify(all));
  } catch {
    /* storage full */
  }
  subs.forEach((f) => f());
}
export const useNewEpisodes = () => useSyncExternalStore((f) => (subs.add(f), () => void subs.delete(f)), () => all);

const answersOf = (l: { server: { id: string }; episodes?: Answer['episodes']; partial?: boolean }[]): Answer[] =>
  l.map((o) => ({ server: o.server.id, episodes: o.episodes ?? [], partial: o.partial }));

/** the viewer opened the series: nothing is new any more */
export function episodesSeen(key: string, found: Parameters<typeof answersOf>[0] = []) {
  if (!all[key]) return;
  const { news: _, ...rest } = found.length ? look(all[key], answersOf(found), Date.now()) : all[key];
  if (all[key].news || found.length) save({ ...all, [key]: rest });
}

interface Needs {
  favourites: () => string[];
  title: (key: string) => Title | undefined;
  resolve: (t: Title) => Promise<Parameters<typeof answersOf>[0]>;
  /** a film plays, a scan runs, or nobody is looking */
  busy: () => boolean;
}

let running = false;
/** when a series was last asked for since the app opened: one whose servers do not answer waits an hour */
const asked = new Map<string, number>();
const RETRY = 3_600_000;
/** one round, one series after the other so nothing else gets slower */
export async function lookForEpisodes(o: Needs) {
  if (running || o.busy()) return;
  running = true;
  try {
    const favs = o.favourites();
    const gone = Object.keys(all).filter((k) => !favs.includes(k));
    if (gone.length) save(Object.fromEntries(Object.entries(all).filter(([k]) => !gone.includes(k))));
    const series = favs.filter((k) => o.title(k)?.type === 'series');
    for (const k of due(all, series, Date.now())) {
      if (o.busy()) return;
      const t = o.title(k);
      if (!t) continue;
      if (Date.now() - (asked.get(k) ?? -RETRY) < RETRY) continue;
      asked.set(k, Date.now());
      const got = answersOf(await o.resolve(t)).filter((a) => a.episodes.length);
      if (got.length && o.favourites().includes(k)) save({ ...all, [k]: look(all[k], got, Date.now()) });
    }
  } finally {
    running = false;
  }
}
