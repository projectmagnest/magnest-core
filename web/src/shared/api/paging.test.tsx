import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { describe, expect, it } from 'vitest';
import { ApiError } from './client';
import { type PageOf, usePagedQuery } from './paging';

interface Row {
  id: string;
}

function wrapper() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
}

const rows = (...ids: string[]): Row[] => ids.map((id) => ({ id }));
const getId = (row: Row) => row.id;

describe('usePagedQuery', () => {
  it('joins the pages in order and knows when the list ends', async () => {
    const pages: Record<string, PageOf<Row>> = {
      first: { items: rows('a', 'b'), nextCursor: 'c1' },
      c1: { items: rows('c'), nextCursor: null },
    };
    const asked: (string | undefined)[] = [];
    const fetchPage = (after: string | undefined) => {
      asked.push(after);
      return Promise.resolve(pages[after ?? 'first'] ?? { items: [] });
    };
    const { result } = renderHook(() => usePagedQuery({ queryKey: ['rows'], fetchPage, getId }), {
      wrapper: wrapper(),
    });

    await waitFor(() => {
      expect(result.current.items).toHaveLength(2);
    });
    expect(result.current.hasMore).toBe(true);
    act(() => {
      result.current.loadMore();
    });
    await waitFor(() => {
      expect(result.current.items.map(getId)).toEqual(['a', 'b', 'c']);
    });
    expect(result.current.hasMore).toBe(false);
    expect(asked).toEqual([undefined, 'c1']);
  });

  it('shows an item only once when it comes again on a later page', async () => {
    const fetchPage = (after: string | undefined) =>
      Promise.resolve(
        after ? { items: rows('b', 'c'), nextCursor: null } : { items: rows('a', 'b'), nextCursor: 'next' },
      );
    const { result } = renderHook(() => usePagedQuery({ queryKey: ['dupes'], fetchPage, getId }), {
      wrapper: wrapper(),
    });

    await waitFor(() => {
      expect(result.current.hasMore).toBe(true);
    });
    act(() => {
      result.current.loadMore();
    });
    await waitFor(() => {
      expect(result.current.items.map(getId)).toEqual(['a', 'b', 'c']);
    });
  });

  it('asks for the next page only once while it loads', async () => {
    let calls = 0;
    const fetchPage = (after: string | undefined) => {
      calls += 1;
      return Promise.resolve(after ? { items: rows('b'), nextCursor: null } : { items: rows('a'), nextCursor: 'n' });
    };
    const { result } = renderHook(() => usePagedQuery({ queryKey: ['once'], fetchPage, getId }), {
      wrapper: wrapper(),
    });

    await waitFor(() => {
      expect(result.current.hasMore).toBe(true);
    });
    act(() => {
      result.current.loadMore();
    });
    act(() => {
      result.current.loadMore();
    });
    await waitFor(() => {
      expect(result.current.items).toHaveLength(2);
    });
    expect(calls).toBe(2);
  });

  it('starts over from the first page when the server refuses the cursor', async () => {
    let refuse = true;
    const asked: (string | undefined)[] = [];
    const fetchPage = (after: string | undefined) => {
      asked.push(after);
      if (after && refuse) {
        refuse = false;
        return Promise.reject(new ApiError(400, 'paging.cursor-invalid', 'refused'));
      }
      return Promise.resolve(after ? { items: rows('b'), nextCursor: null } : { items: rows('a'), nextCursor: 'old' });
    };
    const { result } = renderHook(() => usePagedQuery({ queryKey: ['restart'], fetchPage, getId }), {
      wrapper: wrapper(),
    });

    await waitFor(() => {
      expect(result.current.hasMore).toBe(true);
    });
    act(() => {
      result.current.loadMore();
    });
    await waitFor(() => {
      expect(asked).toEqual([undefined, 'old', undefined]);
    });
    await waitFor(() => {
      expect(result.current.items.map(getId)).toEqual(['a']);
    });
    expect(result.current.error).toBeNull();
  });

  it('keeps the loaded items when a later page fails for another reason', async () => {
    const fetchPage = (after: string | undefined) =>
      after
        ? Promise.reject(new ApiError(503, undefined, 'down'))
        : Promise.resolve({ items: rows('a'), nextCursor: 'n' });
    const { result } = renderHook(() => usePagedQuery({ queryKey: ['fails'], fetchPage, getId }), {
      wrapper: wrapper(),
    });

    await waitFor(() => {
      expect(result.current.hasMore).toBe(true);
    });
    act(() => {
      result.current.loadMore();
    });
    await waitFor(() => {
      expect(result.current.loadMoreFailed).toBe(true);
    });
    expect(result.current.items.map(getId)).toEqual(['a']);
    expect(result.current.error).toBeNull();
  });
});
