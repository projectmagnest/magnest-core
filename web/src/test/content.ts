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
  /** Item ids with the time each was added and its section, newest first. */
  items: { itemId: string; addedAt: string; sectionId?: string | null }[];
  /** Its sections (CORE-SEC-1). */
  sections: FakeSection[];
  /** Hidden from the library (CORE-HID-1). */
  hidden?: boolean;
}

interface FakeSection {
  id: string;
  name: string;
  createdAt: string;
}

/** Puts sections into [one]: each with a name and the ids of its images (which must be in the collection). */
export function withSections(one: FakeCollection, sections: { name: string; itemIds?: string[] }[]): FakeCollection {
  sections.forEach((entry, index) => {
    const id = `00000000-0000-0000-0004-${one.id.slice(-6)}${String(index + 1).padStart(6, '0')}`;
    one.sections.push({ id, name: entry.name, createdAt: new Date(Date.UTC(2026, 11, 2, index)).toISOString() });
    for (const itemId of entry.itemIds ?? []) {
      const row = one.items.find((candidate) => candidate.itemId === itemId);
      if (row) row.sectionId = id;
    }
  });
  return one;
}

/** [one] hidden from the library (CORE-HID-1). */
export function hidden(one: FakeCollection): FakeCollection {
  return { ...one, hidden: true };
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
    sections: [],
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
  /** Ids of images stored compressed from the start (CORE-COMP-1); the others are originals of 3.2 MB. */
  compressed?: string[];
  /** The user's size and quality (CORE-IMG-14). */
  compression?: Schemas['CompressionSettings'];
  /** "Always compress images" is on (CORE-IMG-16). */
  alwaysCompress?: boolean;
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
  compressed = [],
  compression = { maxSide: 1024, quality: 95 },
  alwaysCompress = false,
}: FakeContentOptions = {}) {
  const settings = { ...compression, alwaysCompress, defaultMaxSide: 1024, defaultQuality: 95 };
  /** How each image is stored; the ones not listed are originals of 3.2 MB. */
  const stored = new Map<string, { compressed: boolean; keepOriginal: boolean }>(
    compressed.map((id) => [id, { compressed: true, keepOriginal: false }]),
  );
  const compressedNow = (id: string) => stored.get(id)?.compressed === true;
  const sizeOf = (id: string) => (compressedNow(id) ? 298_000 : 3_200_000);
  const storageOf = (one: GridImage): Schemas['ImageStorage'] => {
    const state = stored.get(one.id) ?? { compressed: false, keepOriginal: false };
    if (state.compressed) {
      return {
        storedAs: 'compressed',
        maxSide: settings.maxSide,
        quality: settings.quality,
        originalWidth: 2400,
        originalHeight: 3240,
        originalSize: 3_200_000,
        keepOriginal: false,
        canCompress: false,
        suggestCompress: false,
      };
    }
    return {
      storedAs: 'original',
      keepOriginal: state.keepOriginal,
      canCompress: !one.animated,
      suggestCompress: !one.animated && !state.keepOriginal,
    };
  };
  /** Compression runs not yet seen; each finishes when it is asked for the second time. */
  const runs: (Schemas['CompressionRun'] & { asked: number; itemIds: string[] })[] = [];
  const runToApi = (run: (typeof runs)[number]): Schemas['CompressionRun'] => ({
    id: run.id,
    state: run.state,
    total: run.total,
    compressed: run.compressed,
    skipped: run.skipped,
    failed: run.failed,
    freedBytes: run.freedBytes,
    startedAt: run.startedAt,
    finishedAt: run.finishedAt ?? null,
  });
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
      const withIt = (trashedWith.get(id) ?? []).filter((itemId) => trashedItems.has(itemId)).length;
      return [
        {
          id,
          name: one.name,
          imageCount: all.length,
          newestImages: all.slice(0, 4),
          ...dates(id),
          ...(one.hidden ? { hidden: true } : {}),
          ...(withIt > 0 ? { imagesTrashedWithIt: withIt } : {}),
        },
      ];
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
  /** The server's rule (CORE-HID-4): hidden when in a collection outside the trash and all such collections are hidden. */
  const shownInLibrary = (itemId: string) => {
    const holders = inCollection(itemId);
    return holders.length === 0 || holders.some((one) => !one.hidden);
  };
  const library = () => live().filter((one) => shownInLibrary(one.id));
  /** Images of [one], not in the trash, in no other collection outside the trash. */
  const onlyIn = (one: FakeCollection) =>
    collectionImages(one).filter((entry) => inCollection(entry.id).every((holder) => holder.id === one.id));
  /** Images of [one] that no other shown collection holds: those that leave the library on hiding. */
  const shownOnlyBy = (one: FakeCollection) =>
    collectionImages(one).filter((entry) =>
      inCollection(entry.id).every((holder) => holder.id === one.id || holder.hidden),
    );
  /** Images that went to the trash with a collection (CORE-HID-6), by collection id. */
  const trashedWith = new Map<string, string[]>();
  const collectionImages = (one: FakeCollection) =>
    one.items.flatMap((entry) => {
      const found = live().find((candidate) => candidate.id === entry.itemId);
      return found ? [{ ...found, addedAt: entry.addedAt, sectionId: entry.sectionId ?? null }] : [];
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
      sectionCount: one.sections.length,
      imagesOutsideSections: all.filter((entry) => !entry.sectionId).length,
      hidden: one.hidden ?? false,
    };
  };
  /** Sections deleted, with the images that were in them, for "Undo" (CORE-SEC-8). */
  const deletedSections = new Map<string, { section: FakeSection; collectionId: string; itemIds: string[] }>();
  const sectionImages = (one: FakeCollection, sectionId: string) =>
    collectionImages(one).filter((entry) => entry.sectionId === sectionId);
  /** Newest addition first, else creation (CORE-SEC-1). */
  const sectionsOf = (one: FakeCollection) =>
    one.sections
      .map((section) => {
        const rows = one.items.filter((entry) => entry.sectionId === section.id);
        const sortAt = [section.createdAt, ...rows.map((entry) => entry.addedAt)].sort().at(-1) ?? section.createdAt;
        return { section, sortAt };
      })
      .sort((a, b) => b.sortAt.localeCompare(a.sortAt))
      .map(({ section }) => section);
  const sectionToApi = (one: FakeCollection, section: FakeSection): Schemas['Section'] => {
    const all = sectionImages(one, section.id);
    const [newest] = all;
    return {
      id: section.id,
      collectionId: one.id,
      name: section.name,
      imageCount: all.length,
      ...(newest ? { newestImage: newest } : {}),
      createdAt: section.createdAt,
    };
  };
  const sectionTaken = (one: FakeCollection, name: string, except?: string) =>
    one.sections.some((section) => section.id !== except && section.name.toLowerCase() === name.trim().toLowerCase());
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

  const estimate = (itemIds: string[]): Schemas['CompressionEstimate'] => {
    const mine = itemIds.flatMap((id) => live().filter((one) => one.id === id));
    const toCompress = mine.filter((one) => !one.animated && !compressedNow(one.id));
    return {
      toCompress: toCompress.length,
      alreadyCompressed: mine.filter((one) => compressedNow(one.id)).length,
      animated: mine.filter((one) => one.animated && !compressedNow(one.id)).length,
      estimatedFreedBytes: toCompress.length * 2_900_000,
      sharedFiles: 0,
      compression: { maxSide: settings.maxSide, quality: settings.quality },
    };
  };
  const compressOne = (id: string) => {
    stored.set(id, { compressed: true, keepOriginal: false });
    return 3_200_000 - 298_000;
  };

  server.use(
    http.get('*/api/v1/images/save-options', () =>
      HttpResponse.json({
        limits: { maxFileSize: 35_000_000, maxPixels: 100_000_000 },
        compression: { maxSide: settings.maxSide, quality: settings.quality },
        originalsAllowed: !settings.alwaysCompress,
        lastSaveMode: settings.alwaysCompress ? 'compressed' : profile.imageSaveMode,
        diskSpace: { state: 'ok' },
      } satisfies Schemas['SaveOptions']),
    ),
    http.get('*/api/v1/users/me/image-settings', () =>
      HttpResponse.json({
        maxSide: settings.maxSide,
        quality: settings.quality,
        alwaysCompress: settings.alwaysCompress,
      } satisfies Schemas['ImageSettings']),
    ),
    http.put('*/api/v1/users/me/image-settings', async ({ request }) => {
      Object.assign(settings, (await request.json()) as Schemas['ImageSettingsChange']);
      return HttpResponse.json({
        maxSide: settings.maxSide,
        quality: settings.quality,
        alwaysCompress: settings.alwaysCompress,
      } satisfies Schemas['ImageSettings']);
    }),
    http.get('*/api/v1/admin/image-settings', () =>
      HttpResponse.json({
        defaultMaxSide: settings.defaultMaxSide,
        defaultQuality: settings.defaultQuality,
        alwaysCompress: settings.alwaysCompress,
      } satisfies Schemas['ServerImageSettings']),
    ),
    http.put('*/api/v1/admin/image-settings', async ({ request }) => {
      Object.assign(settings, (await request.json()) as Schemas['ServerImageSettings']);
      return HttpResponse.json({
        defaultMaxSide: settings.defaultMaxSide,
        defaultQuality: settings.defaultQuality,
        alwaysCompress: settings.alwaysCompress,
      } satisfies Schemas['ServerImageSettings']);
    }),
    http.post('*/api/v1/items/compression-estimate', async ({ request }) =>
      HttpResponse.json(estimate(((await request.json()) as Schemas['ItemIds']).itemIds)),
    ),
    http.put('*/api/v1/items/:id/keep-original', ({ params }) => {
      const id = String(params['id']);
      if (!live().some((one) => one.id === id)) return notFound('content.item-not-found');
      stored.set(id, { compressed: compressedNow(id), keepOriginal: true });
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/items/:id/compression', ({ params }) => {
      const found = live().find((one) => one.id === params['id']);
      if (!found) return notFound('content.item-not-found');
      if (found.animated) return HttpResponse.json(problem(409, 'content.image-animated'), { status: 409 });
      if (compressedNow(found.id))
        return HttpResponse.json(problem(409, 'content.image-already-compressed'), { status: 409 });
      const freedBytes = compressOne(found.id);
      return HttpResponse.json({
        item: {
          image: { ...found, format: 'webp' },
          size: sizeOf(found.id),
          screenshot: false,
          storage: storageOf(found),
          collections: [],
        },
        freedBytes,
      } satisfies Schemas['CompressionResult']);
    }),
    http.post('*/api/v1/compression-runs', async ({ request }) => {
      const itemIds = ((await request.json()) as Schemas['ItemIds']).itemIds;
      const run: (typeof runs)[number] = {
        id: `00000000-0000-0000-0003-${String(runs.length + 1).padStart(12, '0')}`,
        state: 'running',
        total: itemIds.length,
        compressed: 0,
        skipped: 0,
        failed: 0,
        freedBytes: 0,
        startedAt: new Date().toISOString(),
        asked: 0,
        itemIds,
      };
      runs.push(run);
      return HttpResponse.json(runToApi(run), { status: 202 });
    }),
    http.get('*/api/v1/compression-runs', () => {
      for (const run of runs) {
        run.asked++;
        if (run.state === 'running' && run.asked >= 2) {
          const found = estimate(run.itemIds);
          for (const id of run.itemIds) {
            const one = live().find((candidate) => candidate.id === id);
            if (one && !one.animated && !compressedNow(id)) run.freedBytes += compressOne(id);
          }
          run.compressed = found.toCompress;
          run.skipped = run.total - found.toCompress;
          run.state = 'finished';
          run.finishedAt = new Date().toISOString();
        }
      }
      return HttpResponse.json({
        items: runs.map(runToApi),
      } satisfies Schemas['CompressionRunList']);
    }),
    http.post('*/api/v1/compression-runs/:id/seen', ({ params }) => {
      const index = runs.findIndex((run) => run.id === params['id']);
      if (index >= 0) runs.splice(index, 1);
      return new HttpResponse(null, { status: 204 });
    }),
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
        const holders = inCollection(earlier.id);
        const hiddenIn = shownInLibrary(earlier.id) ? undefined : holders[0]?.id;
        return HttpResponse.json({
          duplicateOf: {
            itemId: earlier.id,
            savedAt: earlier.savedAt,
            ...(hiddenIn ? { collectionId: hiddenIn } : {}),
          },
        });
      }
      const target = find(query.get('collectionId') ?? undefined);
      if (query.get('collectionId') && !target) return notFound('content.collection-not-found');
      const sectionId = query.get('sectionId');
      if (sectionId && !target?.sections.some((section) => section.id === sectionId))
        return notFound('content.section-not-found');
      const saved = image(1000 + images.length, { title: null });
      images.unshift(saved);
      uploaded.set(text, saved);
      target?.items.unshift({ itemId: saved.id, addedAt: saved.savedAt, sectionId });
      return HttpResponse.json({ item: saved }, { status: 201 });
    }),
    http.get('*/api/v1/library/counts', () =>
      HttpResponse.json({ images: library().length, unsorted: unsorted().length }),
    ),
    http.get('*/api/v1/library/items', ({ request }) =>
      HttpResponse.json(page(library(), new URL(request.url).searchParams)),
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
    http.delete('*/api/v1/collections/:id', ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      if (new URL(request.url).searchParams.get('withImages') === 'true') {
        const going = onlyIn(one).map((entry) => entry.id);
        for (const id of going) moveToTrash(trashedItems, id);
        trashedWith.set(one.id, going);
      }
      moveToTrash(trashedCollections, one.id);
      return new HttpResponse(null, { status: 204 });
    }),
    http.put('*/api/v1/collections/:id/hidden', ({ params }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const images = one.hidden ? 0 : shownOnlyBy(one).length;
      one.hidden = true;
      return HttpResponse.json({ images } satisfies Schemas['LibraryChange']);
    }),
    http.delete('*/api/v1/collections/:id/hidden', ({ params }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const images = one.hidden ? shownOnlyBy(one).length : 0;
      one.hidden = false;
      return HttpResponse.json({ images } satisfies Schemas['LibraryChange']);
    }),
    http.get('*/api/v1/collections/:id/trash-check', ({ params }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      return HttpResponse.json({
        imageCount: collectionImages(one).length,
        imagesInNoOtherCollection: onlyIn(one).length,
      } satisfies Schemas['CollectionTrashCheck']);
    }),
    http.post('*/api/v1/collections/:id/restore', ({ params, request }) => {
      const one = collections.find((candidate) => candidate.id === params['id']);
      if (!one || !trashedCollections.has(one.id)) return notFound('content.collection-not-found');
      if (new URL(request.url).searchParams.get('withImages') === 'true') {
        for (const id of trashedWith.get(one.id) ?? []) forget(trashedItems, id);
        trashedWith.delete(one.id);
      }
      forget(trashedCollections, one.id);
      if (taken(one.name, one.id)) one.name = `${one.name} 2`;
      return HttpResponse.json(toApi(one));
    }),
    http.get('*/api/v1/collections/:id/items', ({ params, request }) => {
      const one = find(params['id']);
      const query = new URL(request.url).searchParams;
      const all = one ? collectionImages(one) : [];
      return one
        ? HttpResponse.json(
            page(query.get('outsideSections') === 'true' ? all.filter((entry) => !entry.sectionId) : all, query),
          )
        : notFound('content.collection-not-found');
    }),
    http.get('*/api/v1/collections/:id/sections', ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      return HttpResponse.json(
        page(
          sectionsOf(one).map((section) => sectionToApi(one, section)),
          new URL(request.url).searchParams,
        ),
      );
    }),
    http.post('*/api/v1/collections/:id/sections', async ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const body = (await request.json()) as Schemas['SectionDetails'];
      if (sectionTaken(one, body.name))
        return HttpResponse.json(problem(409, 'content.section-name-taken'), { status: 409 });
      const created: FakeSection = {
        id: `00000000-0000-0000-0005-${String(one.sections.length + deletedSections.size + 1).padStart(12, '0')}`,
        name: body.name.trim(),
        createdAt: new Date().toISOString(),
      };
      one.sections.push(created);
      return HttpResponse.json(sectionToApi(one, created), { status: 201 });
    }),
    http.get('*/api/v1/collections/:id/sections/:sectionId', ({ params }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const section = one.sections.find((candidate) => candidate.id === params['sectionId']);
      return section ? HttpResponse.json(sectionToApi(one, section)) : notFound('content.section-not-found');
    }),
    http.put('*/api/v1/collections/:id/sections/:sectionId', async ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const section = one.sections.find((candidate) => candidate.id === params['sectionId']);
      if (!section) return notFound('content.section-not-found');
      const body = (await request.json()) as Schemas['SectionDetails'];
      if (sectionTaken(one, body.name, section.id))
        return HttpResponse.json(problem(409, 'content.section-name-taken'), { status: 409 });
      section.name = body.name.trim();
      return HttpResponse.json(sectionToApi(one, section));
    }),
    http.delete('*/api/v1/collections/:id/sections/:sectionId', ({ params }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const section = one.sections.find((candidate) => candidate.id === params['sectionId']);
      if (!section) return notFound('content.section-not-found');
      const rows = one.items.filter((entry) => entry.sectionId === section.id);
      const imagesMovedBack = sectionImages(one, section.id).length;
      for (const row of rows) row.sectionId = null;
      one.sections = one.sections.filter((candidate) => candidate !== section);
      deletedSections.set(section.id, { section, collectionId: one.id, itemIds: rows.map((row) => row.itemId) });
      return HttpResponse.json({ imagesMovedBack } satisfies Schemas['SectionDeletion']);
    }),
    http.post('*/api/v1/collections/:id/sections/:sectionId/restore', ({ params }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const deleted = deletedSections.get(String(params['sectionId']));
      if (deleted?.collectionId !== one.id) return notFound('content.section-not-found');
      deletedSections.delete(deleted.section.id);
      if (sectionTaken(one, deleted.section.name)) deleted.section.name = `${deleted.section.name} 2`;
      one.sections.push(deleted.section);
      for (const row of one.items) {
        if (deleted.itemIds.includes(row.itemId) && !row.sectionId) row.sectionId = deleted.section.id;
      }
      return HttpResponse.json(sectionToApi(one, deleted.section));
    }),
    http.get('*/api/v1/collections/:id/sections/:sectionId/items', ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const sectionId = String(params['sectionId']);
      if (!one.sections.some((section) => section.id === sectionId)) return notFound('content.section-not-found');
      return HttpResponse.json(page(sectionImages(one, sectionId), new URL(request.url).searchParams));
    }),
    http.post('*/api/v1/collections/:id/item-sections', async ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const body = (await request.json()) as Schemas['SectionPlacements'];
      const unknown = body.items.some(
        (entry) => entry.sectionId && !one.sections.some((section) => section.id === entry.sectionId),
      );
      if (unknown) return notFound('content.section-not-found');
      const before: Schemas['SectionPlacement'][] = [];
      for (const entry of body.items) {
        const row = one.items.find((candidate) => candidate.itemId === entry.itemId);
        if (!row) continue;
        before.push({ itemId: row.itemId, sectionId: row.sectionId ?? null });
        row.sectionId = entry.sectionId ?? null;
      }
      return HttpResponse.json({ items: before } satisfies Schemas['SectionPlacements']);
    }),

    http.post('*/api/v1/collections/:id/items', async ({ params, request }) => {
      const one = find(params['id']);
      if (!one) return notFound('content.collection-not-found');
      const body = (await request.json()) as Schemas['CollectionAdditions'];
      for (const entry of body.items) {
        if (!one.items.some((existing) => existing.itemId === entry.itemId)) {
          const sectionId = one.sections.some((section) => section.id === entry.sectionId)
            ? (entry.sectionId ?? null)
            : null;
          one.items.unshift({ itemId: entry.itemId, addedAt: entry.addedAt ?? new Date().toISOString(), sectionId });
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
      const inGrid = find(query.get('collectionId') ?? '') ?? collection(0, '');
      const grid =
        query.get('in') === 'collection'
          ? collectionImages(inGrid)
          : query.get('in') === 'section'
            ? sectionImages(inGrid, query.get('sectionId') ?? '')
            : query.get('in') === 'outside-sections'
              ? collectionImages(inGrid).filter((entry) => !entry.sectionId)
              : query.get('in') === 'unsorted'
                ? unsorted()
                : query.get('in') === 'library'
                  ? live()
                  : [];
      const index = grid.findIndex((one) => one.id === found.id);
      return HttpResponse.json({
        image: found,
        size: sizeOf(found.id),
        screenshot: false,
        storage: storageOf(found),
        collections: inCollection(found.id).map((one) => {
          const sectionId = one.items.find((entry) => entry.itemId === found.id)?.sectionId;
          const section = one.sections.find((candidate) => candidate.id === sectionId);
          return {
            id: one.id,
            name: one.name,
            ...(section ? { section: { id: section.id, name: section.name } } : {}),
          };
        }),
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
    settings,
    runs,
    /** Whether the image is stored compressed now. */
    compressedNow,
  };
}
