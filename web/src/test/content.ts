import { http, HttpResponse } from 'msw';
import type { Schemas } from '@/shared/api';
import { problem } from './handlers';
import { server } from './server';

type GridImage = Schemas['GridImage'];

/** Image [n] of a test library: ids end in [n], saved one minute apart, newest last. */
export function image(n: number, extra: Partial<GridImage> = {}): GridImage {
  return {
    id: `00000000-0000-0000-0001-${String(n).padStart(12, '0')}`,
    title: `Image ${String(n)}`,
    width: 800,
    height: 600,
    format: 'jpeg',
    animated: false,
    animatedPreview: false,
    savedAt: new Date(Date.UTC(2026, 11, 14, 10, n)).toISOString(),
    ...extra,
  };
}

interface FakeCollection {
  id: string;
  name: string;
  description?: string;
  createdAt: string;
  /** Item ids with the time each was added, newest first. */
  items: { itemId: string; addedAt: string }[];
}

export function collection(n: number, name: string, itemIds: string[] = []): FakeCollection {
  return {
    id: `00000000-0000-0000-0002-${String(n).padStart(12, '0')}`,
    name,
    createdAt: new Date(Date.UTC(2026, 11, 1, n)).toISOString(),
    items: itemIds.map((itemId, index) => ({
      itemId,
      addedAt: new Date(Date.UTC(2026, 11, 15, 10, 59 - index)).toISOString(),
    })),
  };
}

interface Request {
  method: string;
  path: string;
  query: URLSearchParams;
  body: unknown;
}

/**
 * A fake content server for page tests, with state: the library ([images], newest first), [collections] and the
 * trash. Grids answer [pageSize] images per part. Every request is recorded in `requests`.
 */
interface FakeContentOptions {
  images?: GridImage[];
  /** The save mode in the user's profile (CORE-IMG-3). */
  saveMode?: Schemas['SaveMode'];
  /**
   * The answer to an upload instead of saving it, e.g. a problem; called with the file's text and the query.
   * Answers `undefined` to save as usual.
   */
  uploadAnswer?: (text: string, query: URLSearchParams) => Response | undefined;
  collections?: FakeCollection[];
  pageSize?: number;
  /** More details of single images (description, source page). */
  details?: Record<string, Partial<Schemas['ItemDetail']>>;
  /** Ids of images and collections in the trash from the start, deleted in this order (CORE-TRASH-2). */
  inTrash?: string[];
  /** When things in the trash are deleted for good, by id; otherwise [trashDays] after deletion. */
  purgeAt?: Record<string, string>;
  trashDays?: number;
}

export function fakeContent({
  images = [],
  collections = [],
  pageSize = 50,
  details = {},
  saveMode = 'original',
  uploadAnswer,
  inTrash = [],
  purgeAt = {},
  trashDays = 30,
}: FakeContentOptions = {}) {
  /** Uploaded files by their text, with the image saved from each; the same text again is a duplicate. */
  const uploaded = new Map<string, GridImage>();
  const profile = { username: 'robin', displayName: 'Robin', imageSaveMode: saveMode };
  const trashedItems = new Set<string>();
  const trashedCollections = new Set<string>();
  /** When each thing went to the trash, by id. */
  const deletedAt = new Map<string, string>();
  const moveToTrash = (ids: Set<string>, id: string) => {
    ids.add(id);
    deletedAt.set(id, new Date().toISOString());
  };
  for (const id of inTrash) {
    if (images.some((one) => one.id === id)) trashedItems.add(id);
    else trashedCollections.add(id);
    deletedAt.set(id, new Date(Date.now() - (inTrash.length - inTrash.indexOf(id)) * 60_000).toISOString());
  }
  const dates = (id: string) => {
    const at = deletedAt.get(id) ?? new Date().toISOString();
    return {
      deletedAt: at,
      purgeAt: purgeAt[id] ?? new Date(new Date(at).getTime() + trashDays * 86_400_000).toISOString(),
    };
  };
  /** Last deleted first. */
  const newestDeleted = (ids: Set<string>) =>
    [...ids].sort((a, b) => dates(b).deletedAt.localeCompare(dates(a).deletedAt));
  const trashedImages = () =>
    newestDeleted(trashedItems).flatMap((id) => {
      const found = images.find((one) => one.id === id);
      return found ? [{ image: found, ...dates(id) }] : [];
    });
  const trashedCollectionList = () =>
    newestDeleted(trashedCollections).flatMap((id) => {
      const one = collections.find((candidate) => candidate.id === id);
      if (!one) return [];
      const all = collectionImages(one);
      return [{ id, name: one.name, imageCount: all.length, newestImages: all.slice(0, 4), ...dates(id) }];
    });
  const forget = (ids: Set<string>, id: string) => {
    ids.delete(id);
    deletedAt.delete(id);
  };
  const requests: Request[] = [];
  const live = () => images.filter((one) => !trashedItems.has(one.id));
  const liveCollections = () => collections.filter((one) => !trashedCollections.has(one.id));
  const inCollection = (itemId: string) =>
    liveCollections().filter((one) => one.items.some((entry) => entry.itemId === itemId));
  const unsorted = () => live().filter((one) => inCollection(one.id).length === 0);
  const collectionImages = (one: FakeCollection) =>
    one.items.flatMap((entry) => {
      const found = live().find((candidate) => candidate.id === entry.itemId);
      return found ? [{ ...found, addedAt: entry.addedAt }] : [];
    });
  const toApi = (one: FakeCollection): Schemas['Collection'] => {
    const all = collectionImages(one);
    return {
      id: one.id,
      name: one.name,
      description: one.description ?? null,
      imageCount: all.length,
      newestImages: all.slice(0, 6),
      createdAt: one.createdAt,
    };
  };
  const page = <T>(all: T[], query: URLSearchParams) => {
    const start = Number(query.get('after') ?? '0');
    const size = Number(query.get('limit') ?? String(pageSize));
    const end = start + Math.min(size, pageSize);
    return { items: all.slice(start, end), ...(end < all.length ? { nextCursor: String(end) } : {}) };
  };
  const find = (id: string | readonly string[] | undefined) => liveCollections().find((one) => one.id === id);
  const notFound = (code: string) => HttpResponse.json(problem(404, code), { status: 404 });
  const taken = (name: string, except?: string) =>
    liveCollections().some((one) => one.id !== except && one.name.toLowerCase() === name.trim().toLowerCase());

  async function record({ request }: { request: globalThis.Request }) {
    const url = new URL(request.url);
    const json = request.headers.get('content-type')?.includes('application/json') === true;
    const text = json ? await request.clone().text() : '';
    requests.push({
      method: request.method,
      path: url.pathname,
      query: url.searchParams,
      body: text ? (JSON.parse(text) as unknown) : undefined,
    });
  }
  server.events.on('request:start', (args) => void record(args));

  server.use(
    http.get('*/api/v1/users/me/profile', () => HttpResponse.json(profile)),
    http.put('*/api/v1/users/me/image-save-mode', async ({ request }) => {
      profile.imageSaveMode = ((await request.json()) as Schemas['ImageSaveModeChange']).imageSaveMode;
      return HttpResponse.json(profile);
    }),
    http.post('*/api/v1/images', async ({ request }) => {
      const query = new URL(request.url).searchParams;
      const text = await request.text();
      const answer = uploadAnswer?.(text, query);
      if (answer) return answer;
      const earlier = uploaded.get(text);
      if (earlier && !trashedItems.has(earlier.id) && query.get('duplicates') !== 'save') {
        return HttpResponse.json({ duplicateOf: { itemId: earlier.id, savedAt: earlier.savedAt } });
      }
      const target = find(query.get('collectionId') ?? undefined);
      if (query.get('collectionId') && !target) return notFound('content.collection-not-found');
      const saved = image(1000 + images.length, { title: null });
      images.unshift(saved);
      uploaded.set(text, saved);
      target?.items.unshift({ itemId: saved.id, addedAt: saved.savedAt });
      return HttpResponse.json({ item: saved }, { status: 201 });
    }),
    http.get('*/api/v1/library/counts', () =>
      HttpResponse.json({ images: live().length, unsorted: unsorted().length }),
    ),
    http.get('*/api/v1/library/items', ({ request }) =>
      HttpResponse.json(page(live(), new URL(request.url).searchParams)),
    ),
    http.get('*/api/v1/library/unsorted/items', ({ request }) =>
      HttpResponse.json(page(unsorted(), new URL(request.url).searchParams)),
    ),
    http.get('*/api/v1/collections', ({ request }) =>
      HttpResponse.json(page(liveCollections().map(toApi), new URL(request.url).searchParams)),
    ),
    http.post('*/api/v1/collections', async ({ request }) => {
      const body = (await request.json()) as Schemas['CollectionDetails'];
      if (taken(body.name)) return HttpResponse.json(problem(409, 'content.collection-name-taken'), { status: 409 });
      const created = collection(collections.length + 100, body.name.trim());
      collections.unshift(created);
      return HttpResponse.json(toApi(created), { status: 201 });
    }),
    http.get('*/api/v1/collections/:id', ({ params }) => {
      const one = find(params['id']);
      return one ? HttpResponse.json(toApi(one)) : notFound('content.collection-not-found');
    }),
    http.put('*/api/v1/collections/:id', async ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const body = (await request.json()) as Schemas['CollectionDetails'];
      if (taken(body.name, one.id))
        return HttpResponse.json(problem(409, 'content.collection-name-taken'), { status: 409 });
      one.name = body.name.trim();
      one.description = body.description ?? '';
      return HttpResponse.json(toApi(one));
    }),
    http.delete('*/api/v1/collections/:id', ({ params }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      moveToTrash(trashedCollections, one.id);
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/collections/:id/restore', ({ params }) => {
      const one = collections.find((candidate) => candidate.id === params['id']);
      if (!one || !trashedCollections.has(one.id)) return notFound('content.collection-not-found');
      forget(trashedCollections, one.id);
      if (taken(one.name, one.id)) one.name = `${one.name} 2`;
      return HttpResponse.json(toApi(one));
    }),
    http.get('*/api/v1/collections/:id/items', ({ params, request }) => {
      const one = find(params['id']);
      return one
        ? HttpResponse.json(page(collectionImages(one), new URL(request.url).searchParams))
        : notFound('content.collection-not-found');
    }),
    http.post('*/api/v1/collections/:id/items', async ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const body = (await request.json()) as Schemas['CollectionAdditions'];
      for (const entry of body.items) {
        if (!one.items.some((existing) => existing.itemId === entry.itemId)) {
          one.items.unshift({ itemId: entry.itemId, addedAt: entry.addedAt ?? new Date().toISOString() });
        }
      }
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/collections/:id/items/removal', async ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const body = (await request.json()) as Schemas['ItemIds'];
      const removed = one.items.filter((entry) => body.itemIds.includes(entry.itemId));
      one.items = one.items.filter((entry) => !body.itemIds.includes(entry.itemId));
      return HttpResponse.json({ items: removed });
    }),
    http.get('*/api/v1/items/:id', ({ params, request }) => {
      const found = live().find((one) => one.id === params['id']);
      if (!found) return notFound('content.item-not-found');
      const query = new URL(request.url).searchParams;
      const grid =
        query.get('in') === 'collection'
          ? collectionImages(find(query.get('collectionId') ?? '') ?? collection(0, ''))
          : query.get('in') === 'unsorted'
            ? unsorted()
            : query.get('in') === 'library'
              ? live()
              : [];
      const index = grid.findIndex((one) => one.id === found.id);
      return HttpResponse.json({
        image: found,
        size: 3_200_000,
        screenshot: false,
        collections: inCollection(found.id).map((one) => ({ id: one.id, name: one.name })),
        previousId: index > 0 ? (grid[index - 1]?.id ?? null) : null,
        nextId: index >= 0 ? (grid[index + 1]?.id ?? null) : null,
        ...details[found.id],
      } satisfies Schemas['ItemDetail']);
    }),
    http.put('*/api/v1/items/:id/details', async ({ params, request }) => {
      const found = live().find((one) => one.id === params['id']);
      if (!found) return notFound('content.item-not-found');
      const body = (await request.json()) as Schemas['ItemDetailsUpdate'];
      found.title = body.title || null;
      details[found.id] = { ...details[found.id], description: body.description || null };
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/items/trash', async ({ request }) => {
      for (const id of ((await request.json()) as Schemas['ItemIds']).itemIds) moveToTrash(trashedItems, id);
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/items/restore', async ({ request }) => {
      for (const id of ((await request.json()) as Schemas['ItemIds']).itemIds) forget(trashedItems, id);
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/items/collection-count', async ({ request }) => {
      const ids = ((await request.json()) as Schemas['ItemIds']).itemIds;
      return HttpResponse.json({ count: ids.filter((id) => inCollection(id).length > 0).length });
    }),
    http.get('*/api/v1/trash', () =>
      HttpResponse.json({
        days: trashDays,
        images: trashedItems.size,
        collections: trashedCollections.size,
      } satisfies Schemas['TrashSummary']),
    ),
    http.get('*/api/v1/trash/items', ({ request }) =>
      HttpResponse.json(page(trashedImages(), new URL(request.url).searchParams)),
    ),
    http.get('*/api/v1/trash/collections', ({ request }) =>
      HttpResponse.json(page(trashedCollectionList(), new URL(request.url).searchParams)),
    ),
    http.get('*/api/v1/trash/items/:id', ({ params }) => {
      const id = String(params['id']);
      const found = images.find((one) => one.id === id);
      if (!found || !trashedItems.has(id)) return notFound('content.item-not-found');
      return HttpResponse.json({
        image: found,
        size: 3_200_000,
        ...dates(id),
        collections: inCollection(id).map((one) => ({ id: one.id, name: one.name })),
      } satisfies Schemas['TrashedImageDetail']);
    }),
    http.post('*/api/v1/trash/items/deletion', async ({ request }) => {
      for (const id of ((await request.json()) as Schemas['ItemIds']).itemIds) {
        if (!trashedItems.has(id)) continue;
        forget(trashedItems, id);
        images.splice(
          images.findIndex((one) => one.id === id),
          1,
        );
      }
      return new HttpResponse(null, { status: 204 });
    }),
    http.delete('*/api/v1/trash/collections/:id', ({ params }) => {
      const id = String(params['id']);
      if (!trashedCollections.has(id)) return notFound('content.collection-not-found');
      forget(trashedCollections, id);
      collections.splice(
        collections.findIndex((one) => one.id === id),
        1,
      );
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/trash/emptying', () => {
      for (const id of [...trashedItems])
        images.splice(
          images.findIndex((one) => one.id === id),
          1,
        );
      for (const id of [...trashedCollections])
        collections.splice(
          collections.findIndex((one) => one.id === id),
          1,
        );
      trashedItems.clear();
      trashedCollections.clear();
      deletedAt.clear();
      return new HttpResponse(null, { status: 204 });
    }),
  );

  return {
    requests,
    /** The bodies of the requests to [path] with [method]. */
    bodies: (method: string, path: string | RegExp) =>
      requests
        .filter((one) => one.method === method && (typeof path === 'string' ? one.path === path : path.test(one.path)))
        .map((one) => one.body),
    trashedItems,
    trashedCollections,
    collections,
    images,
    profile,
  };
}
