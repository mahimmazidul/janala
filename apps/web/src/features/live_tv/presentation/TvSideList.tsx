import type { Channel } from '@janala/core';
import { forwardRef, useEffect, useImperativeHandle, useRef, useState, type ReactNode } from 'react';
import { stepAt, stride } from '../domain/sideSteps';

/** rows in view; the remote's place stays in the middle */
const ROWS = 9;
/** nobody presses anything for this long: the list goes away by itself */
const IDLE_MS = 5000;
/** the channel opens once the remote rests on it this long: running past twenty channels opens one, not twenty */
const REST_MS = 600;
/** presses closer together than this are one long press (old Samsung TVs don't mark repeats) */
const HELD_MS = 200;
/** the order stays put this long while going through it, though the channel check keeps sorting the page's list */
const KEEP_MS = 60_000;

export interface TvSideListHandle {
  isOpen: () => boolean;
  /** ↑ ↓: to the channel above (-1) or below (1) */
  move: (by: 1 | -1) => void;
  /** ← →: the first press only shows the list, then the category before / after */
  tab: (by: 1 | -1) => void;
  /** OK: opens the chosen channel at once, or puts the list away when it already plays */
  ok: () => void;
  close: () => void;
}

interface Open {
  tab: string;
  list: Channel[];
  /** where the remote is; -1 = a category just opened that doesn't have the playing channel */
  at: number;
}

/**
 * TV: the channels of a category at the right edge while the picture goes on. It has its own state, so a press redraws
 * these few rows and not the whole Live TV page (thousands of channels, slow TVs).
 */
export const TvSideList = forwardRef<
  TvSideListHandle,
  {
    /** the categories in order, and the one the viewer is in */
    tabs: string[];
    tab: string;
    listOf: (tab: string) => Channel[];
    label: (tab: string) => string;
    cur: string;
    keyOf: (c: Channel) => string;
    logo: (c: Channel) => ReactNode;
    isFav: (c: Channel) => boolean;
    onPick: (c: Channel, tab: string) => void;
    bn: boolean;
  }
>(function TvSideList(props, ref) {
  const p = useRef(props);
  p.current = props;
  const [open, setOpenState] = useState<Open | null>(null);
  const now = useRef<Open | null>(null); // the latest, also between two presses that come before a redraw
  const setOpen = (o: Open | null) => {
    now.current = o;
    setOpenState(o);
  };
  const kept = useRef<{ tab: string; list: Channel[]; used: number } | null>(null);
  const idle = useRef(0);
  const rest = useRef(0);
  const run = useRef({ by: 0, n: 0, last: 0 });
  useEffect(
    () => () => {
      clearTimeout(idle.current);
      clearTimeout(rest.current);
    },
    [],
  );

  const find = (l: Channel[], key: string) => l.findIndex((c) => p.current.keyOf(c) === key);
  const close = () => {
    clearTimeout(idle.current);
    clearTimeout(rest.current);
    setOpen(null);
  };
  const wake = () => {
    if (kept.current) kept.current.used = Date.now();
    clearTimeout(idle.current);
    idle.current = window.setTimeout(close, IDLE_MS);
  };
  const start = (): Open => {
    const { tab: at, listOf, cur } = p.current;
    let tab = at;
    let list = listOf(tab);
    if (!list.length) list = listOf((tab = 'all')); // no favourites yet, or a search that found nothing
    const k = kept.current;
    if (k?.tab === tab && find(k.list, cur) >= 0) {
      const same = Date.now() - k.used < KEEP_MS && k.list.length === list.length;
      // (a channel that turned out to be off air left the page's list: go on from its old place)
      if (same || find(list, cur) < 0) list = k.list;
    }
    kept.current = { tab, list, used: Date.now() };
    return { tab, list, at: find(list, cur) };
  };
  const pick = (o: Open) => {
    clearTimeout(rest.current);
    const c = o.list[o.at];
    if (c && p.current.keyOf(c) !== p.current.cur) p.current.onPick(c, o.tab);
  };

  useImperativeHandle(
    ref,
    () => ({
      isOpen: () => !!now.current,
      move: (by) => {
        const o = now.current ?? start();
        const t = Date.now();
        const r = run.current;
        const held = r.by === by && t - r.last < HELD_MS;
        run.current = { by, n: held ? r.n + 1 : 0, last: t };
        const next = { ...o, at: stepAt(o.at, by * stride(run.current.n), o.list.length, held) };
        setOpen(next);
        wake();
        clearTimeout(rest.current);
        rest.current = window.setTimeout(() => pick(next), REST_MS);
      },
      tab: (by) => {
        const o = now.current;
        wake();
        clearTimeout(rest.current);
        if (!o) return setOpen(start());
        const { tabs, listOf, cur } = p.current;
        const from = tabs.indexOf(o.tab);
        for (let i = 1; i <= tabs.length; i++) {
          const tab = tabs[(((from < 0 && by < 0 ? 0 : from) + i * by) % tabs.length + tabs.length) % tabs.length];
          const list = listOf(tab);
          if (!list.length) continue;
          kept.current = { tab, list, used: Date.now() };
          return setOpen({ tab, list, at: find(list, cur) });
        }
      },
      ok: () => {
        const o = now.current;
        if (!o) return;
        const to = o.at < 0 ? { ...o, at: 0 } : o;
        if (p.current.keyOf(to.list[to.at]) === p.current.cur) return close();
        setOpen(to);
        wake();
        pick(to);
      },
      close,
    }),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [],
  );

  if (!open) return null;
  const { keyOf, cur, bn } = props;
  const from = Math.max(0, Math.min(open.at - (ROWS >> 1), open.list.length - ROWS));
  const rows = open.list.slice(from, from + ROWS);
  return (
    <div data-tv-side className="absolute bottom-0 right-0 top-0 flex flex-col bg-black/80 px-5 py-6 text-left" style={{ width: '27rem' }}>
      <div className="flex shrink-0 items-center text-white">
        <span className="text-3xl leading-none text-white/60">‹</span>
        <span className="mx-2 min-w-0 flex-1 truncate text-center text-xl font-black">{props.label(open.tab)}</span>
        <span className="text-3xl leading-none text-white/60">›</span>
      </div>
      <div className="mt-1 shrink-0 text-center text-sm font-semibold text-white/60">
        {open.at >= 0 ? `${(open.at + 1).toLocaleString(bn ? 'bn-BD' : 'en-US')} / ` : ''}
        {open.list.length.toLocaleString(bn ? 'bn-BD' : 'en-US')}
      </div>
      <div className="mt-3 flex min-h-0 flex-1 flex-col">
        {rows.map((c, i) => {
          const here = from + i === open.at;
          const on = keyOf(c) === cur;
          return (
            <div
              key={keyOf(c)}
              data-here={here || undefined}
              className={`flex items-center rounded-xl px-3 ${here ? 'bg-white text-black' : 'text-white'}`}
              style={{ height: `${100 / ROWS}%` }}
            >
              <span className={`flex h-12 w-20 shrink-0 items-center justify-center overflow-hidden rounded-lg bg-white ${here ? 'ring-1 ring-black/20' : ''}`}>{props.logo(c)}</span>
              <span className="ml-3 min-w-0 flex-1 truncate text-lg font-bold">{c.name}</span>
              {props.isFav(c) && <span className="ml-2 shrink-0 text-base text-rose-500">♥</span>}
              {on && <span className="ml-2 shrink-0 rounded bg-brand px-1.5 py-1 text-xs font-black leading-none text-white">LIVE</span>}
            </div>
          );
        })}
      </div>
      <p className="mt-3 shrink-0 text-center text-sm text-white/70">{bn ? '↑ ↓ চ্যানেল (চেপে ধরলে দ্রুত) · ← → ধরন' : '↑ ↓ channel (hold to run) · ← → category'}</p>
    </div>
  );
});
