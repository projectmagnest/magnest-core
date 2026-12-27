import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { Menu } from './Menu';

const items = Array.from({ length: 6 }, (_, n) => ({ label: `Choice ${String(n + 1)}`, onSelect: vi.fn() }));

/** Puts the button at [box] on a 1000 × 800 screen and makes every list [height] px tall and 220 px wide. */
function layout(box: { top: number; left: number }, height: number) {
  vi.spyOn(window, 'innerHeight', 'get').mockReturnValue(800);
  vi.spyOn(window, 'innerWidth', 'get').mockReturnValue(1000);
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue(
    DOMRect.fromRect({ x: box.left, y: box.top, width: 40, height: 36 }),
  );
  vi.spyOn(HTMLElement.prototype, 'scrollHeight', 'get').mockReturnValue(height);
  vi.spyOn(HTMLElement.prototype, 'offsetWidth', 'get').mockReturnValue(220);
}

describe('Menu', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('opens under the button where there is room', async () => {
    layout({ top: 100, left: 100 }, 300);
    render(<Menu label="Actions" trigger="…" items={items} align="start" />);
    await userEvent.click(screen.getByRole('button', { name: 'Actions' }));

    const list = screen.getByRole('menu');
    expect(list.className).not.toMatch(/up/);
    expect(list.className).toMatch(/start/);
    expect(list.style.maxHeight).toBe('');
  });

  it('opens above a button near the bottom of the screen, and lines up with its other edge at the right', async () => {
    layout({ top: 740, left: 900 }, 300);
    render(<Menu label="Actions" trigger="…" items={items} align="start" />);
    await userEvent.click(screen.getByRole('button', { name: 'Actions' }));

    const list = screen.getByRole('menu');
    expect(list.className).toMatch(/up/);
    expect(list.className).toMatch(/end/);
  });

  it('scrolls when it is taller than the room on either side', async () => {
    layout({ top: 380, left: 100 }, 1000);
    render(<Menu label="Actions" trigger="…" items={items} />);
    await userEvent.click(screen.getByRole('button', { name: 'Actions' }));

    expect(screen.getByRole('menu').style.maxHeight).toBe('370px');
  });
});
