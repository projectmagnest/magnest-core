import { useEffect, useState } from 'react';

/** Seconds left until [until] (epoch milliseconds), counting down once a second; 0 when there is nothing to wait. */
export function useSecondsLeft(until: number | undefined): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (until === undefined) return undefined;
    const tick = () => {
      setNow(Date.now());
    };
    const first = setTimeout(tick, 0);
    const timer = setInterval(tick, 1000);
    return () => {
      clearTimeout(first);
      clearInterval(timer);
    };
  }, [until]);
  if (until === undefined) return 0;
  return Math.max(0, Math.ceil((until - now) / 1000));
}

/** A wait in the unit a person thinks in: seconds below a minute, otherwise whole minutes (rounded up). */
export function waitUnit(seconds: number): { unit: 'seconds' | 'minutes'; count: number } {
  return seconds < 60 ? { unit: 'seconds', count: seconds } : { unit: 'minutes', count: Math.ceil(seconds / 60) };
}
