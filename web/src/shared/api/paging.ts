import { useInfiniteQuery, useQueryClient, type QueryKey } from '@tanstack/react-query';
import { useEffect, useMemo } from 'react';
import { ApiError } from './client';

/** One part of a long list, as every paged operation answers (api-spec/docs/api-conventions.md#paged-lists). */
export interface PageOf<T> {
  items: T[];
  nextCursor?: string | null;
}

export const CURSOR_INVALID = 'paging.cursor-invalid';

interface PagedQueryOptions<T> {
  /** Includes every filter, so a new filter starts from the first page. */
  queryKey: QueryKey;
  /** Loads the page after [after] (`undefined`: the first page) with the same filters. */
  fetchPage: (after: string | undefined) => Promise<PageOf<T>>;
  /** Items that come twice (their sort value changed while scrolling) are shown once. */
  getId: (item: T) => string;
  enabled?: boolean;
}

/**
 * A list loaded in parts (keyset paging, platform/persistence/docs/paging.md) on TanStack's infinite queries:
 * `items` of all loaded pages without repeats, `loadMore` for the next page. When the server refuses a cursor
 * (`paging.cursor-invalid`: the server's sort or format changed) the list starts over from the first page.
 */
export function usePagedQuery<T>({ queryKey, fetchPage, getId, enabled = true }: PagedQueryOptions<T>) {
  const queryClient = useQueryClient();
  const query = useInfiniteQuery({
    queryKey,
    queryFn: ({ pageParam }) => fetchPage(pageParam),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (last: PageOf<T>) => last.nextCursor ?? undefined,
    enabled,
  });

  const cursorRefused = query.error instanceof ApiError && query.error.code === CURSOR_INVALID;
  useEffect(() => {
    if (cursorRefused) void queryClient.resetQueries({ queryKey, exact: true });
    // queryKey is compared by value by TanStack; the effect only has to run when a cursor was refused.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [cursorRefused, queryClient]);

  const items = useMemo(() => {
    const seen = new Set<string>();
    const all: T[] = [];
    for (const page of query.data?.pages ?? []) {
      for (const item of page.items) {
        const id = getId(item);
        if (seen.has(id)) continue;
        seen.add(id);
        all.push(item);
      }
    }
    return all;
  }, [query.data, getId]);

  const { hasNextPage, isFetchingNextPage, fetchNextPage } = query;
  return {
    items,
    isPending: query.isPending,
    /** The first page failed; a failed later page keeps what was loaded and sets `loadMoreFailed`. */
    error: query.data ? null : query.error,
    loadMoreFailed: query.isFetchNextPageError,
    hasMore: hasNextPage,
    isLoadingMore: isFetchingNextPage,
    /** Loads the first page again after it failed. */
    retry: () => {
      void query.refetch();
    },
    loadMore: () => {
      // One request at a time: without cancelRefetch: false, a second call would cancel and repeat the running one.
      if (hasNextPage) void fetchNextPage({ cancelRefetch: false });
    },
  };
}
