import { describe, expect, it, vi } from 'vitest';
import { ApiError } from '@/shared/api';
import type { UploadOptions, UploadResult } from './api';
import { UploadManager } from './uploads';

interface Call {
  file: File;
  options: UploadOptions;
  resolve: (result: UploadResult) => void;
  reject: (error: unknown) => void;
}

/** A server whose answers the test gives by hand, one call at a time. */
function fakeSend() {
  const calls: Call[] = [];
  const send = vi.fn(
    (file: File, options: UploadOptions) =>
      new Promise<UploadResult>((resolve, reject) => {
        calls.push({ file, options, resolve, reject });
        options.signal?.addEventListener('abort', () => {
          reject(new DOMException('aborted', 'AbortError'));
        });
      }),
  );
  return { send, calls };
}

const files = (...names: string[]) =>
  names.map((name) => ({ file: new File([name], name, { type: 'image/png' }), previewUrl: '' }));
const saved = (id: string): UploadResult => ({
  item: {
    id,
    width: 1,
    height: 1,
    format: 'png',
    animated: false,
    animatedPreview: false,
    savedAt: '2026-12-20T10:00:00Z',
  },
});
const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

describe('UploadManager', () => {
  it('CORE-IMG-6: sends three files at once and the next as soon as one is done; each saved image is announced', async () => {
    const { send, calls } = fakeSend();
    const onSaved = vi.fn();
    const manager = new UploadManager({ send, onSaved });

    manager.add(files('a', 'b', 'c', 'd'), { collectionId: 'c1', name: 'Skies' }, 'compressed');
    expect(calls.map((call) => call.file.name)).toEqual(['a', 'b', 'c']);
    expect(calls[0]?.options).toMatchObject({ mode: 'compressed', collectionId: 'c1', saveDuplicate: false });
    expect(manager.getSnapshot().map((upload) => upload.status)).toEqual([
      'uploading',
      'uploading',
      'uploading',
      'waiting',
    ]);
    expect(manager.busy).toBe(true);

    calls[1]?.resolve(saved('i2'));
    await flush();
    expect(onSaved).toHaveBeenCalledTimes(1);
    expect(calls.map((call) => call.file.name)).toEqual(['a', 'b', 'c', 'd']);
    expect(manager.getSnapshot()[1]?.status).toBe('saved');
  });

  it('CORE-IMG-6: shows the progress of each file', () => {
    const { send, calls } = fakeSend();
    const manager = new UploadManager({ send, onSaved: vi.fn() });
    manager.add(files('a'), {}, 'original');

    calls[0]?.options.onProgress?.(1);

    expect(manager.getSnapshot()[0]?.sent).toBe(1);
  });

  it('CORE-IMG-6: a failed upload can be retried without choosing the file again; a refused one cannot', async () => {
    const { send, calls } = fakeSend();
    const manager = new UploadManager({ send, onSaved: vi.fn() });
    manager.add(files('lost', 'damaged'), {}, 'original');

    calls[0]?.reject(new ApiError(0, undefined, 'Connection lost'));
    calls[1]?.reject(new ApiError(422, 'storage.image-unreadable', 'unreadable'));
    await flush();
    const [lost, damaged] = manager.getSnapshot();
    expect(lost?.failure).toEqual({ code: undefined, status: 0, canRetry: true });
    expect(damaged?.failure).toEqual({ code: 'storage.image-unreadable', status: 422, canRetry: false });
    expect(manager.busy).toBe(false);

    manager.retry(lost?.id ?? '');
    manager.retry(damaged?.id ?? '');
    expect(calls.map((call) => call.file.name)).toEqual(['lost', 'damaged', 'lost']);
  });

  it('CORE-IMG-12: a full disk can be retried later', async () => {
    const { send, calls } = fakeSend();
    const manager = new UploadManager({ send, onSaved: vi.fn() });
    manager.add(files('a'), {}, 'original');

    calls[0]?.reject(new ApiError(409, 'storage.disk-full', 'full'));
    await flush();

    expect(manager.getSnapshot()[0]?.failure?.canRetry).toBe(true);
  });

  it('CORE-IMG-6: "Cancel the rest" stops what is not finished; saved images stay', async () => {
    const { send, calls } = fakeSend();
    const manager = new UploadManager({ send, onSaved: vi.fn(), parallel: 1 });
    manager.add(files('a', 'b', 'c'), {}, 'original');
    calls[0]?.resolve(saved('i1'));
    await flush();

    manager.cancelRest();
    await flush();

    expect(manager.getSnapshot().map((upload) => [upload.file.name, upload.status])).toEqual([['a', 'saved']]);
    expect(calls).toHaveLength(2);
    expect(calls[1]?.options.signal?.aborted).toBe(true);
  });

  it('CORE-IMG-7: duplicates are held back; "Save all anyway" sends them again to be saved, "Skip all" drops them', async () => {
    const { send, calls } = fakeSend();
    const manager = new UploadManager({ send, onSaved: vi.fn() });
    manager.add(files('a', 'b'), {}, 'original');
    for (const call of calls) call.resolve({ duplicateOf: { itemId: 'old', savedAt: '2026-11-03T10:00:00Z' } });
    await flush();
    expect(manager.getSnapshot().map((upload) => upload.status)).toEqual(['duplicate', 'duplicate']);

    manager.saveDuplicates();
    expect(calls.slice(2).map((call) => [call.file.name, call.options.saveDuplicate])).toEqual([
      ['a', true],
      ['b', true],
    ]);
    calls[2]?.resolve({ duplicateOf: { itemId: 'old', savedAt: '2026-11-03T10:00:00Z' } });
    calls[3]?.resolve(saved('new'));
    await flush();

    manager.skipDuplicates();
    expect(manager.getSnapshot().map((upload) => upload.status)).toEqual(['saved']);
  });

  it('a new round after the last one ended starts with an empty list', async () => {
    const { send, calls } = fakeSend();
    const manager = new UploadManager({ send, onSaved: vi.fn() });
    manager.add(files('a'), {}, 'original');
    calls[0]?.resolve(saved('i1'));
    await flush();

    manager.add(files('b'), {}, 'original');

    expect(manager.getSnapshot().map((upload) => upload.file.name)).toEqual(['b']);
  });
});
