import { useEffect, useRef, useState } from 'react';

/** After this long without an answer, the update counts as "not back" (the updater's 5 + 5 minutes, and a margin). */
export const NOT_BACK_AFTER_MS = 12 * 60_000;

/**
 * Follows an update from an open page (CORE-UPD-5, 6), once [active]: [answered] is false while the server does not
 * answer, as while it restarts. The page reloads by itself once the server answers again after being away, or once
 * the update has [finished]; [notBack] says that it stayed away too long.
 */
export function useFollowUpdate({
  active = true,
  answered,
  finished,
}: {
  active?: boolean;
  answered: boolean;
  finished: boolean;
}) {
  const awaySince = useRef<number | null>(null);
  const [notBack, setNotBack] = useState(false);

  useEffect(() => {
    if (!active) return undefined;
    if (!answered) {
      awaySince.current ??= Date.now();
      const timer = window.setTimeout(
        () => {
          setNotBack(true);
        },
        Math.max(0, NOT_BACK_AFTER_MS - (Date.now() - awaySince.current)),
      );
      return () => {
        window.clearTimeout(timer);
      };
    }
    if (awaySince.current !== null || finished) {
      window.location.reload();
    }
    return undefined;
  }, [active, answered, finished]);

  return { notBack };
}
