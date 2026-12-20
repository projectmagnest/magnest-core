import { useEffect, useState } from 'react';

/**
 * The selection of a grid (CORE-LIB-4): a checkbox or click while selecting toggles one image, Shift selects everything
 * between the last one and this one, Escape ends it (unless [blocked], when a dialog or menu takes Escape first).
 * Images that left the grid leave the selection ([chosen] are the selected ones still shown).
 */
export function useGridSelection(items: { id: string }[], blocked: boolean) {
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [anchor, setAnchor] = useState<string>();
  const selecting = selected.size > 0;

  const clear = () => {
    setSelected(new Set());
    setAnchor(undefined);
  };

  useEffect(() => {
    if (!selecting || blocked) return undefined;
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setSelected(new Set());
        setAnchor(undefined);
      }
    }
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
    };
  }, [selecting, blocked]);

  const shown = new Set(items.map((image) => image.id));
  const chosen = [...selected].filter((id) => shown.has(id));

  function toggle(itemId: string, range: boolean) {
    const ids = items.map((image) => image.id);
    const from = anchor ? ids.indexOf(anchor) : -1;
    const to = ids.indexOf(itemId);
    setSelected((now) => {
      const next = new Set(now);
      if (range && from >= 0 && to >= 0) {
        for (const id of ids.slice(Math.min(from, to), Math.max(from, to) + 1)) next.add(id);
      } else if (next.has(itemId)) next.delete(itemId);
      else next.add(itemId);
      return next;
    });
    setAnchor(itemId);
  }

  return { selected, selecting, chosen, toggle, clear };
}
