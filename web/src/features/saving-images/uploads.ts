import { ApiError, CONNECTION_LOST } from '@/shared/api';
import type { SaveMode, UploadOptions, UploadResult } from './api';
import { revoke } from './objectUrl';

/** Where a group of files goes: a collection with its name, or Unsorted (no `collectionId`); maybe a section. */
export interface Destination {
  collectionId?: string;
  name?: string;
  sectionId?: string;
  /** The collection is hidden from the library: the message after saving says so (CORE-HID-5). */
  hidden?: boolean;
}

export type UploadStatus = 'waiting' | 'uploading' | 'saved' | 'duplicate' | 'failed';

export interface Upload {
  id: string;
  file: File;
  /** An object URL of the file for the panel's thumbnail; empty where the browser has none. */
  previewUrl: string;
  destination: Destination;
  mode: SaveMode;
  saveDuplicate: boolean;
  status: UploadStatus;
  /** Bytes sent so far. */
  sent: number;
  /** The image already in the library (status `duplicate`). */
  duplicateOf?: { itemId: string; savedAt: string; collectionId?: string | null | undefined } | undefined;
  /** Why it failed (status `failed`): the server's code or HTTP status, and whether trying again may help. */
  failure?: { code?: string | undefined; status: number; canRetry: boolean } | undefined;
}

type Send = (file: File, options: UploadOptions) => Promise<UploadResult>;

interface ManagerOptions {
  send: Send;
  /** An image was saved: grids load again (CORE-IMG-6). */
  onSaved: () => void;
  /** At most this many files at once. */
  parallel?: number;
}

/** A failure that may go away by trying again later: no answer, a server error, a full disk, too many requests. */
function canRetry(error: ApiError): boolean {
  return (
    error.status === CONNECTION_LOST ||
    error.status >= 500 ||
    error.status === 429 ||
    error.code === 'storage.disk-full'
  );
}

/**
 * The uploads of this browser tab (CORE-IMG-5, 6, 7): a few files at once, the rest waiting in order; progress per
 * file; failed files kept with their reason to try again without choosing them again; cancel the rest; duplicates
 * held back until the user decides. Lives outside React so uploads go on while the user moves between pages.
 */
export class UploadManager {
  private uploads: readonly Upload[] = [];
  private readonly running = new Map<string, AbortController>();
  private readonly listeners = new Set<() => void>();
  private readonly send: Send;
  private readonly onSaved: () => void;
  private readonly parallel: number;
  private nextId = 0;

  constructor({ send, onSaved, parallel = 3 }: ManagerOptions) {
    this.send = send;
    this.onSaved = onSaved;
    this.parallel = parallel;
  }

  readonly subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  };

  /** The uploads as they are now; a new array after every change (for `useSyncExternalStore`). */
  readonly getSnapshot = (): readonly Upload[] => this.uploads;

  /** Files are still going out or waiting: closing the tab would lose them. */
  get busy(): boolean {
    return this.uploads.some((upload) => upload.status === 'waiting' || upload.status === 'uploading');
  }

  /** Files with their thumbnail URLs, which the manager revokes once they are off the list. */
  add(files: readonly { file: File; previewUrl: string }[], destination: Destination, mode: SaveMode) {
    // A new round starts clean once the last one is over.
    if (!this.busy) this.clear();
    const added = files.map(({ file, previewUrl }): Upload => {
      this.nextId++;
      return {
        id: `upload-${String(this.nextId)}`,
        file,
        previewUrl,
        destination,
        mode,
        saveDuplicate: false,
        status: 'waiting',
        sent: 0,
      };
    });
    this.set([...this.uploads, ...added]);
    this.pump();
  }

  retry(id: string) {
    this.update(id, (upload) =>
      upload.status === 'failed' && upload.failure?.canRetry === true
        ? { ...upload, status: 'waiting', sent: 0, failure: undefined }
        : upload,
    );
    this.pump();
  }

  /** Stops what is still going out or waiting; saved images stay (CORE-IMG-6). */
  cancelRest() {
    for (const controller of this.running.values()) controller.abort();
    this.running.clear();
    this.remove((upload) => upload.status === 'waiting' || upload.status === 'uploading');
  }

  /** "Save all anyway": the held-back files go out again and are saved this time (CORE-IMG-7). */
  saveDuplicates() {
    this.set(
      this.uploads.map((upload) =>
        upload.status === 'duplicate'
          ? { ...upload, status: 'waiting', sent: 0, saveDuplicate: true, duplicateOf: undefined }
          : upload,
      ),
    );
    this.pump();
  }

  /** "Skip all", or closing the summary: the held-back files are dropped. */
  skipDuplicates() {
    this.remove((upload) => upload.status === 'duplicate');
  }

  /** Forgets everything, stopping what still runs. */
  clear() {
    for (const controller of this.running.values()) controller.abort();
    this.running.clear();
    this.remove(() => true);
  }

  private pump() {
    for (const upload of this.uploads) {
      if (this.running.size >= this.parallel) return;
      if (upload.status === 'waiting') void this.start(upload);
    }
  }

  private async start(upload: Upload) {
    const controller = new AbortController();
    this.running.set(upload.id, controller);
    this.update(upload.id, (now) => ({ ...now, status: 'uploading', sent: 0 }));
    try {
      const result = await this.send(upload.file, {
        mode: upload.mode,
        collectionId: upload.destination.collectionId,
        sectionId: upload.destination.sectionId,
        saveDuplicate: upload.saveDuplicate,
        signal: controller.signal,
        onProgress: (sent) => {
          this.update(upload.id, (now) => (now.status === 'uploading' ? { ...now, sent } : now));
        },
      });
      if (result.duplicateOf) {
        const duplicateOf = result.duplicateOf;
        this.update(upload.id, (now) => ({ ...now, status: 'duplicate', duplicateOf }));
      } else {
        this.update(upload.id, (now) => ({ ...now, status: 'saved', sent: now.file.size }));
        this.onSaved();
      }
    } catch (error) {
      // Cancelled: already taken off the list.
      if (controller.signal.aborted) return;
      const failure =
        error instanceof ApiError
          ? { code: error.code, status: error.status, canRetry: canRetry(error) }
          : { status: CONNECTION_LOST, canRetry: true };
      this.update(upload.id, (now) => ({ ...now, status: 'failed', failure }));
    } finally {
      if (this.running.get(upload.id) === controller) this.running.delete(upload.id);
      this.pump();
    }
  }

  private update(id: string, change: (upload: Upload) => Upload) {
    this.set(this.uploads.map((upload) => (upload.id === id ? change(upload) : upload)));
  }

  private remove(which: (upload: Upload) => boolean) {
    const [gone, kept] = [this.uploads.filter(which), this.uploads.filter((upload) => !which(upload))];
    if (gone.length === 0) return;
    for (const upload of gone) revoke(upload.previewUrl);
    this.set(kept);
  }

  private set(uploads: readonly Upload[]) {
    this.uploads = uploads;
    for (const listener of this.listeners) listener();
  }
}
