/** The remote's ↑ ↓ in the TV channel list. */

/** a held button starts one by one, then takes bigger steps: the far end of a long list is seconds away */
export const stride = (held: number) => (held < 8 ? 1 : held < 20 ? 3 : 10);

/**
 * The place after moving. One press goes round at the ends; a held button stops there, so it never runs past the end
 * and starts again unseen. From nowhere (-1) ↓ begins at the first channel, ↑ at the last.
 */
export function stepAt(at: number, by: number, size: number, held: boolean): number {
  if (!size) return -1;
  if (at < 0) return by > 0 ? 0 : size - 1;
  const to = at + by;
  if (to >= 0 && to < size) return to;
  if (held) return to < 0 ? 0 : size - 1;
  return to < 0 ? size - 1 : 0;
}
