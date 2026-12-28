import { describe, expect, it, vi } from 'vitest';
vi.mock('../../../apps/web/src/lib/problems', () => ({ problem: () => {} }));
import { pageFile, type PageLost } from '../../../apps/web/src/lib/pageFile';

const by = (up: boolean, may = true) => ({ answers: async () => up, mayReload: () => may, reload: vi.fn(), told: vi.fn(), waitMs: 0 });
const gone = () => Promise.reject(new TypeError('Failed to fetch dynamically imported module'));

describe('a page whose file is gone', () => {
  it('a short gap in the line: asked once more, no reload', async () => {
    const b = by(true);
    const load = vi.fn().mockRejectedValueOnce(new Error('x')).mockResolvedValue('page');
    expect(await pageFile(load, b)).toBe('page');
    expect(b.reload).not.toHaveBeenCalled();
  });
  it('an update removed it: one reload, and no error on screen', async () => {
    const b = by(true);
    const r = await Promise.race([pageFile(gone, b).catch(() => 'error'), new Promise((ok) => setTimeout(() => ok('waits'), 50))]);
    expect(r).toBe('waits');
    expect(b.reload).toHaveBeenCalledTimes(1);
    expect(b.told).toHaveBeenCalledTimes(1);
  });
  it('still gone right after a reload: the error screen, never a reload loop', async () => {
    const b = by(true, false);
    const e = (await pageFile(gone, b).catch((x) => x)) as PageLost;
    expect(e.lost).toBeUndefined();
    expect(b.reload).not.toHaveBeenCalled();
  });
  it('nobody answers (hub closed, no internet): no reload, the error says so', async () => {
    const b = by(false);
    const e = (await pageFile(gone, b).catch((x) => x)) as PageLost;
    expect(e.lost).toBe(true);
    expect(b.reload).not.toHaveBeenCalled();
  });
});
