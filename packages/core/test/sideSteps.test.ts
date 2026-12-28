import { describe, expect, it } from 'vitest';
import { stepAt, stride } from '../../../apps/web/src/features/live_tv/domain/sideSteps';

describe('TV channel list: the remote’s ↑ ↓', () => {
  it('one press goes one channel, and round at the ends', () => {
    expect(stepAt(3, 1, 10, false)).toBe(4);
    expect(stepAt(3, -1, 10, false)).toBe(2);
    expect(stepAt(9, 1, 10, false)).toBe(0);
    expect(stepAt(0, -1, 10, false)).toBe(9);
  });
  it('a held button stops at the ends', () => {
    expect(stepAt(95, 10, 100, true)).toBe(99);
    expect(stepAt(4, -10, 100, true)).toBe(0);
  });
  it('a category without the playing channel starts at its first or last', () => {
    expect(stepAt(-1, 1, 10, false)).toBe(0);
    expect(stepAt(-1, -1, 10, false)).toBe(9);
    expect(stepAt(-1, 1, 0, false)).toBe(-1);
  });
  it('holding gets to the end of 1,000 channels within about 120 repeats', () => {
    let at = 0;
    let n = 0;
    while (at < 999) at = stepAt(at, stride(n++), 1000, true);
    expect(n).toBeLessThan(125);
  });
});
