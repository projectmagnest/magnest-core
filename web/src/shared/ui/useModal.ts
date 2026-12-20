import { useEffect, useRef, useEffectEvent } from 'react';

/** Open modals, innermost last: Escape closes only the innermost one (a dialog over a side panel). */
const openModals: symbol[] = [];

/**
 * Behaviour shared by modal surfaces (Dialog, SidePanel): focus moves into [ref] (to the first field, or the surface
 * itself), Escape calls [onClose] when this is the innermost modal, and focus returns to where it was on close.
 */
export function useModal(onClose: () => void) {
  const ref = useRef<HTMLDivElement>(null);
  const close = useEffectEvent(onClose);

  useEffect(() => {
    const me = Symbol('modal');
    openModals.push(me);
    const before = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    const first = ref.current?.querySelector<HTMLElement>('input, textarea, select');
    (first ?? ref.current)?.focus();
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape' && openModals.at(-1) === me) close();
    }
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
      openModals.splice(openModals.indexOf(me), 1);
      before?.focus();
    };
  }, []);

  return ref;
}
