import { useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from 'react';
import styles from './Menu.module.css';

export interface MenuItem {
  label: string;
  /** Leave out for an item with [items]. */
  onSelect?: () => void;
  /** `danger` for destructive actions such as "Move to trash". */
  tone?: 'danger';
  /** Choosing the item shows these in place of the list ("Move to section" → the sections). */
  items?: MenuItem[];
  /** In a list of choices: `true` marks the current one (`menuitemradio`, checked). */
  current?: boolean;
}

interface MenuProps {
  /** The button's accessible name, e.g. "Actions for Night sky". */
  label: string;
  /** The button's content, usually an icon. */
  trigger: ReactNode;
  items: MenuItem[];
  /** Classes of the button (the caller places and styles it). */
  triggerClassName?: string | undefined;
  /** Which edge of the button the menu lines up with. */
  align?: 'start' | 'end';
}

/**
 * A button that opens a list of actions (UI kit menu, `role="menu"`): arrow keys, Home and End move between them,
 * Enter chooses, Escape or a click outside closes and focus returns to the button. An item with `items` shows them
 * in place of the list (one level of choices, such as the sections to move an image to). The list opens above the
 * button when there is more room there, lines up with the other edge when it would leave the screen, and scrolls
 * when it is taller than the room left. Up to 768px it opens as a sheet at
 * the bottom of the screen.
 */
export function Menu({ label, trigger, items, triggerClassName, align = 'end' }: MenuProps) {
  const [open, setOpen] = useState(false);
  // The list shown: the items, or those of the item chosen last.
  const [shown, setShown] = useState<MenuItem[]>();
  // Where the list fits: under the button or above it, lined up with either edge, at most as tall as the room left.
  const [place, setPlace] = useState<{ up: boolean; edge: 'start' | 'end'; maxHeight?: number }>();
  const menuId = useId();
  const button = useRef<HTMLButtonElement>(null);
  const list = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return undefined;
    list.current?.querySelector<HTMLElement>('[role^="menuitem"]')?.focus();
    function onPointer(event: PointerEvent) {
      const target = event.target as Node;
      if (!list.current?.contains(target) && !button.current?.contains(target)) hide();
    }
    document.addEventListener('pointerdown', onPointer);
    return () => {
      document.removeEventListener('pointerdown', onPointer);
    };
  }, [open, shown]);

  useLayoutEffect(() => {
    const element = list.current;
    const trigger = button.current;
    if (!open || !element || !trigger) {
      setPlace(undefined);
      return;
    }
    // Up to 768px the list is a sheet at the bottom of the screen and always fits.
    if (getComputedStyle(element).position === 'fixed') return;
    const margin = 8;
    const box = trigger.getBoundingClientRect();
    const height = element.scrollHeight;
    const width = element.offsetWidth;
    const below = window.innerHeight - box.bottom - margin - 6;
    const above = box.top - margin - 6;
    const up = height > below && above > below;
    const room = up ? above : below;
    const fitsStart = box.left + width <= window.innerWidth - margin;
    const fitsEnd = box.right - width >= margin;
    const edge =
      align === 'start' ? (fitsStart || !fitsEnd ? 'start' : 'end') : fitsEnd || !fitsStart ? 'end' : 'start';
    setPlace({ up, edge, ...(height > room ? { maxHeight: Math.max(room, 120) } : {}) });
  }, [open, shown, align]);

  function hide() {
    setOpen(false);
    setShown(undefined);
  }

  function close() {
    hide();
    button.current?.focus();
  }

  function onKeyDown(event: React.KeyboardEvent) {
    const entries = [...(list.current?.querySelectorAll<HTMLElement>('[role^="menuitem"]') ?? [])];
    const index = entries.indexOf(document.activeElement as HTMLElement);
    const go = (next: number) => {
      event.preventDefault();
      entries[(next + entries.length) % entries.length]?.focus();
    };
    if (event.key === 'ArrowDown') go(index + 1);
    else if (event.key === 'ArrowUp') go(index - 1);
    else if (event.key === 'Home') go(0);
    else if (event.key === 'End') go(entries.length - 1);
    else if (event.key === 'Escape') {
      // Only this menu closes, not a dialog or the selection around it.
      event.stopPropagation();
      event.nativeEvent.stopImmediatePropagation();
      close();
    } else if (event.key === 'Tab') hide();
  }

  return (
    <div className={styles['menu']}>
      <button
        ref={button}
        type="button"
        className={triggerClassName}
        aria-label={label}
        title={label}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        onClick={(event) => {
          event.stopPropagation();
          if (open) hide();
          else setOpen(true);
        }}
      >
        {trigger}
      </button>
      {open && (
        <div
          ref={list}
          id={menuId}
          role="menu"
          aria-label={label}
          className={[styles['list'], styles[place?.edge ?? align], place?.up ? styles['up'] : undefined]
            .filter(Boolean)
            .join(' ')}
          style={place?.maxHeight === undefined ? undefined : { maxHeight: place.maxHeight }}
          onKeyDown={onKeyDown}
          onClick={(event) => {
            event.stopPropagation();
          }}
        >
          {(shown ?? items).map((item) => (
            <button
              key={item.label}
              type="button"
              role={item.current === undefined ? 'menuitem' : 'menuitemradio'}
              aria-checked={item.current}
              aria-haspopup={item.items ? 'menu' : undefined}
              tabIndex={-1}
              className={[
                styles['item'],
                item.tone ? styles[item.tone] : undefined,
                item.current ? styles['current'] : undefined,
              ]
                .filter(Boolean)
                .join(' ')}
              onClick={() => {
                if (item.items) {
                  setShown(item.items);
                  return;
                }
                hide();
                item.onSelect?.();
              }}
            >
              {item.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
