/**
 * A page's code is its own file, fetched the first time the page opens. That file can be gone:
 *  • Janala updated itself while this window stayed open: the PC hub keeps only the newest two versions, the website only
 *    the newest → the same page is opened again in the new version, by itself
 *  • the PC hub was closed, or there is no internet → the error screen says so (components/ErrorBoundary.tsx)
 */
import { problem } from './problems';

/** the error of a page whose file can't be fetched because nobody answers */
export type PageLost = Error & { lost?: boolean };

const AT = 'janala:page-reload';
/** a second loss this soon after a reload is no old version: reloading again would go on for ever */
const AGAIN_MS = 60_000;

/** does the PC hub / the website that this window came from answer? */
export async function originAnswers(): Promise<boolean> {
  try {
    return (await fetch(`./index.html?t=${Date.now()}`, { cache: 'no-store' })).ok;
  } catch {
    return false;
  }
}

/** notes the reload; false = it was done a moment ago, or can't be noted */
function mayReload(): boolean {
  try {
    if (Date.now() - Number(sessionStorage.getItem(AT) ?? 0) < AGAIN_MS) return false;
    sessionStorage.setItem(AT, String(Date.now()));
    return true;
  } catch {
    return false;
  }
}

const REAL = { answers: originAnswers, mayReload, reload: () => location.reload(), told: () => problem('load', 'page file gone, opened again'), waitMs: 700 };

/** for React's lazy(): load a page's file; when it can't be had, once more, then through a reload */
export async function pageFile<T>(load: () => Promise<T>, by = REAL): Promise<T> {
  try {
    return await load();
  } catch {
    await new Promise((r) => setTimeout(r, by.waitMs)); // a short gap in the line
  }
  try {
    return await load();
  } catch (e) {
    const up = await by.answers();
    if (up && by.mayReload()) {
      by.told();
      by.reload();
      return new Promise<T>(() => {}); // the loader stays until the window is new
    }
    if (!up && e instanceof Error) (e as PageLost).lost = true;
    throw e;
  }
}
