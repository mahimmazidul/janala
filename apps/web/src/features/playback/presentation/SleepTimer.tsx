/**
 * What the viewer sees of the sleep timer. The time itself is kept in lib/sleepTimer.ts.
 *  - SleepButton: the moon button in the players, with the menu Off · 30 · 60 · 90 minutes
 *  - SleepCard: the countdown of the last minute (App.tsx puts it over every page)
 * The Android full-screen players draw their own button and card: NextChrome.java.
 */
import { setFocus } from '@noriginmedia/norigin-spatial-navigation';
import { Check, Moon } from 'lucide-react';
import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { Button, F, Zone } from '../../../components/ui';
import { guardBack } from '../../../lib/native';
import { isTV } from '../../../lib/platform';
import { settings } from '../../../lib/settings';
import { setSleep, SLEEP_CHOICES, SLEEP_MORE, SLEEP_WARN_S, sleepLeftS, useSleep, useSomethingPlays } from '../../../lib/sleepTimer';

const bnNum = (v: number | string) => String(v).replace(/\d/g, (d) => '০১২৩৪৫৬৭৮৯'[+d]);
const isBack = (e: KeyboardEvent) => e.keyCode === 10009 || e.keyCode === 461 || e.key === 'Escape' || e.key === 'Backspace';

/** seconds left, looked at again every [everyMs] */
function useLeft(on: boolean, everyMs: number) {
  const [, again] = useState(0);
  useEffect(() => {
    if (!on) return;
    const id = window.setInterval(() => again((x) => x + 1), everyMs);
    return () => clearInterval(id);
  }, [on, everyMs]);
  return sleepLeftS();
}

/** [bn]: the film player's words are English, Live TV's follow the app. [menuAt]: where the menu hangs. */
export function SleepButton({ bn = false, menuAt = 'right-0 top-full mt-2', onOpen, className = '' }: { bn?: boolean; menuAt?: string; onOpen?: (open: boolean) => void; className?: string }) {
  const sleep = useSleep();
  const left = useLeft(sleep.minutes > 0, 5000);
  const [open, setOpen] = useState(false);
  const min = Math.ceil(left / 60);
  const n = (v: number) => (bn ? bnNum(v) : String(v));
  const show = (v: boolean) => {
    setOpen(v);
    onOpen?.(v);
    if (!v) setTimeout(() => setFocus('SLEEP_BTN'), 0);
  };
  useEffect(() => {
    if (!open) return;
    const close = () => (show(false), true);
    const onKey = (e: KeyboardEvent) => {
      if (!isBack(e)) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      close();
    };
    window.addEventListener('keydown', onKey, true);
    const free = guardBack(close);
    return () => {
      window.removeEventListener('keydown', onKey, true);
      free();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);
  return (
    <div className={`relative ${className}`} onClick={(e) => e.stopPropagation()} onDoubleClick={(e) => e.stopPropagation()}>
      <Button focusKey="SLEEP_BTN" variant="glass" icon={<Moon className={`h-5 w-5 ${sleep.minutes ? 'fill-current' : ''}`} />} onPress={() => show(!open)} className="min-h-[2.75rem] !px-3.5 !py-2 text-sm">
        {sleep.minutes ? <span className="whitespace-nowrap tabular-nums">{bn ? `${n(min)} মিনিট` : `${min} min`}</span> : <span className="hidden whitespace-nowrap md:inline">{bn ? 'স্লিপ টাইমার' : 'Sleep timer'}</span>}
      </Button>
      {open && (
        <Zone trap className={`jl-modal absolute z-30 w-60 rounded-2xl bg-neutral-900/95 p-2 shadow-2xl animate-popIn ${menuAt}`}>
          <div className="px-3 pb-2 pt-1 text-sm text-white/60">{bn ? 'এই সময় পর নিজে বন্ধ হবে' : 'Stops by itself after'}</div>
          {[0, ...SLEEP_CHOICES].map((m) => (
            <F
              key={m}
              autoFocus={m === sleep.minutes}
              onPress={() => (setSleep(m), show(false))}
              className={`mb-1 flex min-h-[2.75rem] w-full items-center rounded-xl px-3 text-left text-base font-semibold ${m === sleep.minutes ? 'bg-brand text-white' : 'text-white/85 hover:bg-white/10'} [&.is-focused]:bg-white [&.is-focused]:text-black`}
            >
              <span className="mr-2 inline-block h-4 w-4">{m === sleep.minutes && <Check className="h-4 w-4" />}</span>
              {m ? (bn ? `${n(m)} মিনিট` : `${m} minutes`) : bn ? 'বন্ধ' : 'Off'}
            </F>
          ))}
        </Zone>
      )}
    </div>
  );
}

/** Last minute: "stops in 42 s · Keep playing". The remote's OK keeps playing, Back puts the card away; everything else goes to the player. */
export function SleepCard() {
  const sleep = useSleep();
  const plays = useSomethingPlays();
  const [soon, setSoon] = useState(false);
  const [hidden, setHidden] = useState(0); // the end time whose card was put away
  useEffect(() => {
    setSoon(false);
    if (!sleep.minutes) return;
    const id = window.setTimeout(() => setSoon(true), Math.max(0, (sleepLeftS() - SLEEP_WARN_S) * 1000));
    return () => clearTimeout(id);
  }, [sleep]);
  const on = soon && plays && sleep.minutes > 0 && hidden !== sleep.endsAt;
  const left = useLeft(on, 1000);
  useEffect(() => {
    if (!on) return;
    const away = () => (setHidden(sleep.endsAt), true);
    const onKey = (e: KeyboardEvent) => {
      const ok = isTV() && (e.key === 'Enter' || e.keyCode === 13);
      if (!ok && !isBack(e)) return;
      if (document.querySelector('.jl-modal')) return; // a menu is open: the key is meant for it
      e.preventDefault();
      e.stopImmediatePropagation();
      if (ok) setSleep(SLEEP_MORE);
      else away();
    };
    window.addEventListener('keydown', onKey, true);
    const free = guardBack(away);
    return () => {
      window.removeEventListener('keydown', onKey, true);
      free();
    };
  }, [on, sleep.endsAt]);
  if (!on) return null;
  const bn = settings.get().lang === 'bn';
  return createPortal(
    // avplay-host: Samsung hides everything else over its own player
    <div className="avplay-host pointer-events-none fixed inset-x-0 top-6 z-[120] flex justify-center px-4" data-sleep-card>
      <div className="pointer-events-auto flex items-center rounded-2xl bg-neutral-900/95 py-3 pl-4 pr-3 text-white shadow-2xl ring-1 ring-white/20">
        <Moon className="mr-3 h-6 w-6 shrink-0 fill-current text-amber-300" />
        <div className="mr-4 text-base font-semibold tabular-nums">{bn ? `${bnNum(left)} সেকেন্ড পর বন্ধ হবে` : `Stops in ${left} s`}</div>
        <button type="button" onClick={() => setSleep(SLEEP_MORE)} className="min-h-[2.75rem] shrink-0 cursor-pointer rounded-xl bg-brand px-4 text-sm font-bold text-white active:scale-95">
          {bn ? 'চালু রাখুন' : 'Keep playing'}
          {isTV() && ' (OK)'}
        </button>
      </div>
    </div>,
    document.fullscreenElement ?? document.body,
  );
}
