import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import '@/i18n';
import { LoadMore } from './LoadMore';

type Callback = (entries: { isIntersecting: boolean }[]) => void;

/** jsdom has no IntersectionObserver; this one lets the test say when the end comes into view. */
function fakeObserver() {
  const callbacks: Callback[] = [];
  class FakeIntersectionObserver {
    constructor(callback: Callback) {
      callbacks.push(callback);
    }
    observe() {}
    disconnect() {}
  }
  vi.stubGlobal('IntersectionObserver', FakeIntersectionObserver);
  return { scrollIntoView: () => callbacks.at(-1)?.([{ isIntersecting: true }]) };
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('LoadMore', () => {
  it('offers a button that loads the next part, also without IntersectionObserver', async () => {
    const onLoadMore = vi.fn();
    render(<LoadMore hasMore loading={false} onLoadMore={onLoadMore} shown={50} />);

    await userEvent.setup().click(screen.getByRole('button', { name: 'Show more' }));

    expect(onLoadMore).toHaveBeenCalledOnce();
    expect(screen.getByText('50 items shown')).toBeInTheDocument();
  });

  it('loads the next part when the end of the list comes into view', () => {
    const observer = fakeObserver();
    const onLoadMore = vi.fn();
    render(<LoadMore hasMore loading={false} onLoadMore={onLoadMore} shown={50} />);

    observer.scrollIntoView();

    expect(onLoadMore).toHaveBeenCalledOnce();
  });

  it('does not watch the end while loading, after a failure or at the end of the list', () => {
    const observer = fakeObserver();
    const onLoadMore = vi.fn();
    const { rerender } = render(<LoadMore hasMore loading onLoadMore={onLoadMore} shown={50} />);
    expect(screen.getByRole('button', { name: 'Loading…' })).toBeDisabled();

    rerender(<LoadMore hasMore loading={false} failed onLoadMore={onLoadMore} shown={50} />);
    expect(screen.getByRole('alert')).toHaveTextContent('could not be loaded');
    rerender(<LoadMore hasMore={false} loading={false} onLoadMore={onLoadMore} shown={60} />);
    observer.scrollIntoView();

    expect(onLoadMore).not.toHaveBeenCalled();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});
