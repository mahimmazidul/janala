/**
 * The Movies and Series pages: category and year buttons above a grid of posters, newest first.
 * ক্যাটাগরি বাটন: CATS (id, English, বাংলা)। একবারে কত পোস্টার: PAGE।
 */
import { byCategory, freshness } from '@janala/core';
import { setFocus } from '@noriginmedia/norigin-spatial-navigation';
import { useEffect, useMemo } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import { TitleCard } from './TitleCard';
import { Chip, Zone } from '../../../components/ui';
import { useLang } from '../../../lib/i18n';
import { useKept } from '../../../lib/keepPlace';
import { isTV } from '../../../lib/platform';
import { useStore } from '../../../lib/store';

const CATS: [string, string, string][] = [
  ['all', 'All', 'সব'],
  ['Bangla', 'Bangla', 'বাংলা'],
  ['Hindi', 'Hindi', 'হিন্দি'],
  ['English', 'English', 'ইংরেজি'],
  ['South Indian', 'South', 'সাউথ'],
  ['IMDb Top', 'IMDb Top 250', 'IMDb টপ ২৫০'],
  ['Dual Audio', 'Dual Audio', 'ডুয়াল অডিও'],
  ['Korean', 'Korean', 'কোরিয়ান'],
  ['Animation', 'Animation', 'অ্যানিমেশন'],
  ['Anime', 'Anime', 'অ্যানিমে'],
  ['Documentary', 'Documentary', 'ডকুমেন্টারি'],
  ['Foreign', 'World', 'বিশ্ব'],
];

const SORTS: ['new' | 'rating' | 'popular' | 'year', string, string][] = [
  ['new', 'Newest', 'নতুন আগে'],
  ['rating', 'IMDb ★', 'IMDb রেটিং'],
  ['popular', 'Popular', 'জনপ্রিয়'],
  ['year', 'Release year', 'রিলিজ সাল'],
];

const PAGE = 120;

export function Browse() {
  const lang = useLang();
  const { id = 'movies' } = useParams();
  const catalog = useStore((s) => s.catalog);
  const rows = useStore((s) => s.rows);
  // the chosen category, year and sort live in the address (…/browse/movies?cat=South%20Indian&sort=rating),
  // so coming back from a movie returns to the exact same view
  const [params, setParams] = useSearchParams();
  const cat = params.get('cat') || 'all';
  const year = params.get('year') || 'all';
  const rawSort = params.get('sort') || 'new';
  const sort: 'new' | 'rating' | 'popular' | 'year' =
    rawSort === 'rating' || rawSort === 'popular' || rawSort === 'year' ? rawSort : 'new';
  const setFilter = (c: string, y: string, s: string = sort) => {
    const p: Record<string, string> = {};
    if (c !== 'all') p.cat = c;
    if (y !== 'all') p.year = y;
    if (s !== 'new') p.sort = s;
    setParams(p, { replace: true });
  };
  const setCat = (k: string) => setFilter(k, year, sort);
  const [limit, setLimit] = useKept('limit', PAGE);
  const type = id === 'movies' ? 'movie' : id === 'series' ? 'series' : undefined;
  const row = rows.find((r) => r.id === id);

  // every year this library has (newest first); the oldest ones share one "older" chip
  const years = useMemo(() => {
    if (!type) return [] as string[];
    const ys = [...new Set(catalog.filter((x) => x.type === type && x.year).map((x) => x.year as number))].sort((a, b) => b - a);
    const top = ys.slice(0, 20).map(String);
    return ys.length > 20 ? [...top, 'older'] : top;
  }, [catalog, type]);
  // "IMDb Top 250" only when a server of this ISP has such a folder (DhakaFlix…); the rest always
  const hasImdbTop = useMemo(() => catalog.some((x) => x.type === type && x.categories.includes('IMDb Top')), [catalog, type]);
  const oldestShown = years.length > 1 && years[years.length - 1] === 'older' ? Number(years[years.length - 2]) : 0;

  const list = useMemo(() => {
    let items: typeof catalog;
    if (type) {
      const all = byCategory(catalog, cat, type);
      items =
        year === 'all'
          ? all
          : year === 'older'
            ? all.filter((x) => x.year && x.year < oldestShown)
            : all.filter((x) => String(x.year) === year);
    } else {
      // "See all" for a home row: same filter, whole catalog
      if (!row) return [];
      const keys = new Set(row.items.map((x) => x.key));
      const sample = row.items[0];
      const cats = sample ? sample.categories.filter((c) => row.items.every((x) => x.categories.includes(c))) : [];
      const more = cats.length ? catalog.filter((x) => cats.every((c) => x.categories.includes(c)) && !keys.has(x.key)) : [];
      items = [...row.items, ...more.sort((a, b) => freshness(b) - freshness(a))];
    }
    if (sort === 'new') return items;
    return [...items].sort((a, b) => {
      if (sort === 'rating') return (b.meta?.rating ?? -1) - (a.meta?.rating ?? -1) || freshness(b) - freshness(a);
      if (sort === 'popular') return (b.hits ?? 0) - (a.hits ?? 0) || b.sources.length - a.sources.length || freshness(b) - freshness(a);
      return (b.year ?? 0) - (a.year ?? 0) || freshness(b) - freshness(a);
    });
  }, [catalog, cat, type, row, year, oldestShown, sort]);

  // back from a movie: the remote lands on the same card again (elsewhere keepPlace.ts restores the scroll)
  useEffect(() => {
    if (!isTV()) return;
    let last: string | null = null;
    try {
      last = sessionStorage.getItem('janala:last-title');
    } catch {
      /* no storage */
    }
    const i = last ? list.findIndex((x) => x.key === last) : -1;
    if (i < 0) return;
    if (i >= limit) setLimit(Math.ceil((i + 1) / PAGE) * PAGE);
    const t = window.setTimeout(() => setFocus('B:' + last), 150);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [list.length > 0]);

  const heading = type ? (type === 'movie' ? (lang === 'bn' ? 'মুভি' : 'Movies') : lang === 'bn' ? 'সিরিজ' : 'TV & Web Series') : lang === 'bn' ? row?.titleBn : row?.title;
  const sortInfo = SORTS.find(([k]) => k === sort) ?? SORTS[0];

  return (
    <div className="px-4 pb-10 pt-6 md:px-12 md:pt-10">
      <h1 className="text-3xl font-black md:text-4xl">{heading}</h1>
      <p className="mt-1 text-sm text-white/50">
        {list.length.toLocaleString()} {lang === 'bn' ? 'টাইটেল' : 'titles'} · {lang === 'bn' ? sortInfo[2] : sortInfo[1].toLowerCase()}
      </p>
      {type && (
        <Zone className="no-scrollbar -mx-4 mt-5 flex gap-2 overflow-x-auto px-4 py-1 md:mx-0 md:px-0">
          {CATS.filter(([k]) => k !== 'IMDb Top' || hasImdbTop || cat === k).map(([k, en, bn]) => (
            <Chip key={k} active={cat === k} onPress={() => (setCat(k), setLimit(PAGE))}>
              {lang === 'bn' ? bn : en}
            </Chip>
          ))}
        </Zone>
      )}
      {type && years.length > 1 && (
        <Zone className="no-scrollbar -mx-4 mt-2 flex gap-2 overflow-x-auto px-4 py-1 md:mx-0 md:px-0">
          {['all', ...years].map((y) => (
            <Chip key={y} active={year === y} onPress={() => (setFilter(cat, y, sort), setLimit(PAGE))}>
              {y === 'all' ? (lang === 'bn' ? 'সব সাল' : 'Any year') : y === 'older' ? (lang === 'bn' ? 'পুরোনো' : 'Older') : y}
            </Chip>
          ))}
        </Zone>
      )}
      <Zone className="no-scrollbar -mx-4 mt-2 flex gap-2 overflow-x-auto px-4 py-1 md:mx-0 md:px-0">
        {SORTS.map(([k, en, bn]) => (
          <Chip key={k} active={sort === k} onPress={() => (setFilter(cat, year, k), setLimit(PAGE))}>
            {lang === 'bn' ? bn : en}
          </Chip>
        ))}
      </Zone>
      <Zone className="mt-6 grid grid-cols-3 gap-2.5 sm:grid-cols-[repeat(auto-fill,minmax(9.4rem,1fr))] sm:gap-3 md:gap-4">
        {list.slice(0, limit).map((tt, i) => (
          <TitleCard key={tt.key} title={tt} index={i} focusKey={'B:' + tt.key} fill />
        ))}
      </Zone>
      {list.length > limit && (
        <div className="mt-8 flex justify-center">
          <Chip onPress={() => setLimit(limit + PAGE)}>{lang === 'bn' ? 'আরও দেখুন' : 'Load more'}</Chip>
        </div>
      )}
    </div>
  );
}
