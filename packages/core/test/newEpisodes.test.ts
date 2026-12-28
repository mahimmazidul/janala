/// <reference types="vite/client" />
import { expect, it } from 'vitest';
import { due, look, newsLabel, withNews, type Follow } from '../../../apps/web/src/lib/newEpisodes';

const eps = (season: number, ...n: number[]) => n.map((episode) => ({ season, episode }));
const at = (server: string, episodes: { season: number; episode: number }[], partial = false) => ({ server, episodes, partial });
const H = 3600_000;

it('the first look brings no news, the next episode does', () => {
  const a = look(undefined, [at('A', eps(1, 1, 2, 3))], 1);
  expect(a.news).toBeUndefined();
  expect(look(a, [at('A', eps(1, 1, 2, 3))], 2).news).toBeUndefined();
  const b = look(a, [at('A', eps(1, 1, 2, 3, 4))], 2);
  expect(b.news).toMatchObject({ season: 1, episode: 4, n: 1 });
  expect(newsLabel(b, false)).toBe('New S1 E4');
  // a second one before the viewer looked: counted together, from the first one on
  const c = look(b, [at('A', eps(1, 1, 2, 3, 4, 5))], 3);
  expect(c.news).toMatchObject({ episode: 4, n: 2, at: 3 });
  expect(newsLabel(c, true)).toBe('২টা নতুন পর্ব');
});

it('the same episode on two servers is one', () => {
  const a = look(undefined, [at('A', eps(1, 1)), at('B', eps(1, 1))], 1);
  expect(look(a, [at('A', eps(1, 1, 2)), at('B', eps(1, 1, 2))], 2).news?.n).toBe(1);
});

it('a server that answers for the first time, a season added late and specials are no news', () => {
  const a = look(undefined, [at('A', eps(2, 1, 2))], 1);
  const b = look(a, [at('A', eps(2, 1, 2)), at('B', eps(2, 1, 2, 3))], 2);
  expect(b.news).toBeUndefined();
  expect(look(b, [at('A', eps(2, 1, 2, 3))], 3).news).toBeUndefined(); // known from B by now
  expect(look(a, [at('A', [...eps(1, 1, 2), ...eps(0, 9), ...eps(2, 1, 2)])], 2).news).toBeUndefined();
});

it('a season whose folder did not answer the first time is no news later', () => {
  const a = look(undefined, [at('A', eps(1, 1, 2), true)], 1);
  const b = look(a, [at('A', [...eps(1, 1, 2), ...eps(2, 1, 2)])], 2);
  expect(b.news).toBeUndefined();
  expect(look(b, [at('A', [...eps(1, 1, 2), ...eps(2, 1, 2, 3)])], 3).news).toMatchObject({ season: 2, episode: 3, n: 1 });
});

it('Home shows favourites with news, newest first, for two weeks', () => {
  const f = (t: number): Follow => ({ at: t, srv: ['A'], last: 10_002, news: { season: 1, episode: 2, n: 1, at: t } });
  const all = { a: f(1), b: f(2), c: f(3), d: { at: 1, srv: [], last: 1 } };
  expect(withNews(all, ['a', 'b', 'd'], 10)).toEqual(['b', 'a']);
  expect(withNews(all, ['a'], 15 * 24 * H)).toEqual([]);
  expect(due({ a: { at: 0, srv: [], last: 1 }, b: { at: 5 * H, srv: [], last: 1 } }, ['b', 'a', 'x'], 6 * H)).toEqual(['a', 'x']);
});
