import { useRef, type KeyboardEvent } from 'react';
import styles from './Tabs.module.css';

export interface TabItem<T extends string> {
  id: T;
  label: string;
  /** Shown after the label, muted; left out while unknown. */
  count?: number | undefined;
}

interface TabsProps<T extends string> {
  /** Names the tab list for screen readers. */
  label: string;
  items: TabItem<T>[];
  selected: T;
  onSelect: (id: T) => void;
}

/**
 * UI kit tabs (PRD mockup admin-users-deleted.html): a row of pill tabs with an optional count. Left and right arrow
 * keys, Home and End move between them (WAI-ARIA tabs with automatic activation); only the selected tab is in the
 * tab order. The content below belongs to the selected tab.
 */
export function Tabs<T extends string>({ label, items, selected, onSelect }: TabsProps<T>) {
  const refs = useRef(new Map<T, HTMLButtonElement>());

  function move(event: KeyboardEvent, index: number) {
    const last = items.length - 1;
    const next =
      event.key === 'ArrowRight'
        ? (index + 1) % items.length
        : event.key === 'ArrowLeft'
          ? (index - 1 + items.length) % items.length
          : event.key === 'Home'
            ? 0
            : event.key === 'End'
              ? last
              : undefined;
    const target = next === undefined ? undefined : items[next];
    if (!target) return;
    event.preventDefault();
    onSelect(target.id);
    refs.current.get(target.id)?.focus();
  }

  return (
    <div role="tablist" aria-label={label} className={styles['tabs']}>
      {items.map((item, index) => {
        const active = item.id === selected;
        return (
          <button
            key={item.id}
            ref={(element) => {
              if (element) refs.current.set(item.id, element);
              else refs.current.delete(item.id);
            }}
            type="button"
            role="tab"
            aria-selected={active}
            tabIndex={active ? 0 : -1}
            className={[styles['tab'], active ? styles['selected'] : undefined].filter(Boolean).join(' ')}
            onClick={() => {
              onSelect(item.id);
            }}
            onKeyDown={(event) => {
              move(event, index);
            }}
          >
            {item.label}
            {item.count !== undefined && <span className={styles['count']}>{item.count}</span>}
          </button>
        );
      })}
    </div>
  );
}
