import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useMemo, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useMatch } from 'react-router';
import {
  AddImagesContext,
  COLLECTION_PATH,
  SECTION_PATH,
  contentQueryKey,
  type AddImages,
  type SaveTarget,
} from '@/features/library';
import { ApiError } from '@/shared/api';
import { UploadIcon, useToast } from '@/shared/ui';
import { diskSpaceQueryKey, uploadImage, useDiskSpace, useImageLimits } from './api';
import { checkAll, type CheckedFile } from './fileChecks';
import { revoke } from './objectUrl';
import { SaveDialog } from './SaveDialog';
import { UploadPanel } from './UploadPanel';
import { UploadManager } from './uploads';
import styles from './Saving.module.css';

/** Grids load again at most this often while images are being saved. */
const REFRESH_MS = 600;

/**
 * Adding images on every page of the app shell (CORE-IMG-1 to 7): "Add images" buttons (through
 * [AddImagesContext]), dropping files anywhere, pasting them; one save popup for all three; the upload panel; a
 * warning before the tab is closed during an upload. While the disk is full (CORE-IMG-12) the buttons are off with the
 * reason, and dropped or pasted files get the reason as a message instead of the popup.
 */
export function SavingProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const limits = useImageLimits();
  const showToast = useToast();
  const { t } = useTranslation();
  const diskFull = useDiskSpace().data?.state === 'full';
  const unavailable = diskFull ? t('diskSpace.saveOff') : undefined;
  const [popup, setPopup] = useState<{ files: CheckedFile[]; target: SaveTarget } | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const chooseTarget = useRef<SaveTarget>({});

  const [manager] = useState(() => {
    let timer: ReturnType<typeof setTimeout> | undefined;
    return new UploadManager({
      // A refusal for a full disk shows the warning at once, not only at the next minute.
      send: async (file, options) => {
        try {
          return await uploadImage(file, options);
        } catch (error) {
          if (error instanceof ApiError && error.code === 'storage.disk-full') {
            void queryClient.invalidateQueries({ queryKey: diskSpaceQueryKey });
          }
          throw error;
        }
      },
      // Each saved image shows up in the grids at once, without reloading them for every single file.
      onSaved: () => {
        timer ??= setTimeout(() => {
          timer = undefined;
          void queryClient.invalidateQueries({ queryKey: contentQueryKey });
        }, REFRESH_MS);
      },
    });
  });
  const uploads = useSyncExternalStore(manager.subscribe, manager.getSnapshot);

  // The collection on screen is selected in the popup for dropped and pasted files.
  const collectionMatch = useMatch(COLLECTION_PATH);
  const sectionMatch = useMatch(SECTION_PATH);
  const viewedId = collectionMatch?.params.collectionId ?? sectionMatch?.params.collectionId;
  const viewedSectionId = sectionMatch?.params.sectionId;
  const viewed: SaveTarget =
    viewedId && viewedId !== 'unsorted'
      ? { collectionId: viewedId, ...(viewedSectionId ? { sectionId: viewedSectionId } : {}) }
      : {};
  const viewedRef = useRef(viewed);
  useEffect(() => {
    viewedRef.current = viewed;
  });
  const maxFileSize = limits.data?.maxFileSize;

  const open = useCallback(
    async (files: File[], target: SaveTarget) => {
      if (files.length === 0) return;
      if (unavailable !== undefined) {
        showToast({ text: unavailable });
        return;
      }
      const checked = await checkAll(files, maxFileSize);
      // Files dropped while the popup is open join it.
      setPopup((now) => (now ? { ...now, files: [...now.files, ...checked] } : { files: checked, target }));
    },
    [maxFileSize, unavailable, showToast],
  );

  const context = useMemo<AddImages>(
    () => ({
      choose: (target) => {
        chooseTarget.current = target;
        input.current?.click();
      },
      unavailable,
    }),
    [unavailable],
  );

  // Pasting images from the clipboard; text pastes into fields stay untouched (CORE-IMG-1).
  useEffect(() => {
    const onPaste = (event: ClipboardEvent) => {
      const files = Array.from(event.clipboardData?.files ?? []);
      if (files.length === 0) return;
      event.preventDefault();
      void open(files, viewedRef.current);
    };
    document.addEventListener('paste', onPaste);
    return () => {
      document.removeEventListener('paste', onPaste);
    };
  }, [open]);

  const dragging = useFileDrop((files) => void open(files, viewedRef.current));

  // Closing the tab while files go out asks first (CORE-IMG-6). Held-back duplicates are simply skipped.
  useEffect(() => {
    const onBeforeUnload = (event: BeforeUnloadEvent) => {
      if (manager.busy) event.preventDefault();
    };
    window.addEventListener('beforeunload', onBeforeUnload);
    return () => {
      window.removeEventListener('beforeunload', onBeforeUnload);
    };
  }, [manager]);

  return (
    <AddImagesContext value={context}>
      {children}
      <ChooseInput ref={input} onFiles={(files) => void open(files, chooseTarget.current)} />
      {dragging && <DropOverlay />}
      {popup && (
        <SaveDialog
          files={popup.files}
          target={popup.target}
          viewedId={viewed.collectionId}
          onCancel={() => {
            for (const checked of popup.files) revoke(checked.previewUrl);
            setPopup(null);
          }}
          onSave={(files, destination, mode) => {
            for (const checked of popup.files) if (!files.includes(checked)) revoke(checked.previewUrl);
            setPopup(null);
            manager.add(files, destination, mode);
          }}
        />
      )}
      <UploadPanel manager={manager} uploads={uploads} />
    </AddImagesContext>
  );
}

function ChooseInput({ ref, onFiles }: { ref: React.Ref<HTMLInputElement>; onFiles: (files: File[]) => void }) {
  const { t } = useTranslation();
  return (
    <input
      ref={ref}
      type="file"
      multiple
      accept="image/*,.avif,.heic,.heif"
      aria-label={t('saving.chooseFiles')}
      className={styles['hidden']}
      tabIndex={-1}
      onChange={(event) => {
        const files = Array.from(event.target.files ?? []);
        // The same files can be chosen again next time.
        event.target.value = '';
        onFiles(files);
      }}
    />
  );
}

function hasFiles(event: DragEvent) {
  return event.dataTransfer?.types.includes('Files') === true;
}

/** Files dragged over the page: `true` while they are over it; [onDrop] gets them (CORE-IMG-1). */
function useFileDrop(onDrop: (files: File[]) => void) {
  const [dragging, setDragging] = useState(false);
  const onDropRef = useRef(onDrop);
  useEffect(() => {
    onDropRef.current = onDrop;
  });

  useEffect(() => {
    // Enter and leave come for every element on the way; count them to know when the files left the window.
    let depth = 0;
    const enter = (event: DragEvent) => {
      if (!hasFiles(event)) return;
      depth++;
      setDragging(true);
    };
    const leave = (event: DragEvent) => {
      if (!hasFiles(event)) return;
      depth = Math.max(0, depth - 1);
      if (depth === 0) setDragging(false);
    };
    const over = (event: DragEvent) => {
      if (!hasFiles(event)) return;
      event.preventDefault();
      if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy';
    };
    const drop = (event: DragEvent) => {
      if (!hasFiles(event)) return;
      event.preventDefault();
      depth = 0;
      setDragging(false);
      onDropRef.current(Array.from(event.dataTransfer?.files ?? []));
    };
    window.addEventListener('dragenter', enter);
    window.addEventListener('dragleave', leave);
    window.addEventListener('dragover', over);
    window.addEventListener('drop', drop);
    return () => {
      window.removeEventListener('dragenter', enter);
      window.removeEventListener('dragleave', leave);
      window.removeEventListener('dragover', over);
      window.removeEventListener('drop', drop);
    };
  }, []);
  return dragging;
}

/** The whole page shows that files can be dropped (PRD drop-files.html). */
function DropOverlay() {
  const { t } = useTranslation();
  return (
    <div className={styles['drop']} role="status">
      <div className={styles['dropArea']}>
        <UploadIcon />
        <p className={styles['dropTitle']}>{t('saving.dropTitle')}</p>
        <p className={styles['dropText']}>{t('saving.dropText')}</p>
      </div>
    </div>
  );
}
