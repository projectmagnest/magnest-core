import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { GridTile, Masonry, useGridSelection } from '@/features/library';
import { Alert, Button, LoadMore, SelectionBar, useToast, type MenuItem } from '@/shared/ui';
import { trashedPreviewUrl, useDeleteImagesForever, useTrashedImages, type TrashedImage } from './api';
import { DaysLeft } from './DaysLeft';
import { DeleteImagesDialog } from './TrashDialogs';
import { trashItemPath } from './paths';
import { useTrashActions } from './useTrashActions';

/**
 * The images in the trash in the library's grid, each with the days left (CORE-TRASH-2). The "…" menu and the bar for
 * selected images restore (CORE-TRASH-3) or delete forever after asking (CORE-TRASH-4).
 */
export function TrashImages({ empty }: { empty: ReactNode }) {
  const { t } = useTranslation();
  const toast = useToast();
  const grid = useTrashedImages();
  const actions = useTrashActions();
  const remove = useDeleteImagesForever();
  const [deleting, setDeleting] = useState<string[]>();
  const [busy, setBusy] = useState(false);
  const images = grid.items.map((entry) => entry.image);
  const { selected, selecting, chosen, toggle, clear } = useGridSelection(images, deleting !== undefined);

  async function restore(itemIds: string[]) {
    setBusy(true);
    const done = await actions.restoreImages(itemIds);
    setBusy(false);
    if (done) clear();
  }

  function menuFor(entry: TrashedImage): MenuItem[] {
    const id = entry.image.id;
    return [
      { label: t('trash.restore'), onSelect: () => void restore([id]) },
      {
        label: t('grid.selectOne'),
        onSelect: () => {
          toggle(id, false);
        },
      },
      {
        label: t('trash.deleteForever'),
        tone: 'danger',
        onSelect: () => {
          setDeleting([id]);
        },
      },
    ];
  }

  if (grid.error) {
    return (
      <Alert tone="danger">
        <p>{t('grid.loadFailed')}</p>
        <Button variant="secondary" size="small" onClick={grid.retry}>
          {t('paging.tryAgain')}
        </Button>
      </Alert>
    );
  }
  if (!grid.isPending && grid.items.length === 0) return <>{empty}</>;

  const byId = new Map(grid.items.map((entry) => [entry.image.id, entry]));
  return (
    <>
      <Masonry images={images} label={t('trash.images')}>
        {(image) => {
          const entry = byId.get(image.id);
          if (!entry) return null;
          return (
            <GridTile
              image={image}
              to={trashItemPath(image.id)}
              preview={(size) => trashedPreviewUrl(image.id, size)}
              selected={selected.has(image.id)}
              selecting={selecting}
              menu={menuFor(entry)}
              onToggle={toggle}
              badge={<DaysLeft purgeAt={entry.purgeAt} onImage />}
            />
          );
        }}
      </Masonry>
      <LoadMore
        hasMore={grid.hasMore}
        loading={grid.isLoadingMore}
        failed={grid.loadMoreFailed}
        onLoadMore={grid.loadMore}
        shown={grid.items.length}
      />
      {chosen.length > 0 && (
        <SelectionBar
          label={t('grid.selection')}
          summary={t('grid.selected', { count: chosen.length })}
          clearLabel={t('grid.clearSelection')}
          onClear={clear}
        >
          <Button variant="secondary" size="small" disabled={busy} onClick={() => void restore(chosen)}>
            {t('trash.restore')}
          </Button>
          <Button
            variant="danger-outline"
            size="small"
            disabled={busy}
            onClick={() => {
              setDeleting(chosen);
            }}
          >
            {t('trash.deleteForever')}
          </Button>
        </SelectionBar>
      )}
      {deleting && (
        <DeleteImagesDialog
          count={deleting.length}
          pending={remove.isPending}
          failed={remove.isError}
          onClose={() => {
            setDeleting(undefined);
            remove.reset();
          }}
          onConfirm={() => {
            remove.mutate(deleting, {
              onSuccess: () => {
                toast({ text: t('trash.deleted', { count: deleting.length }) });
                setDeleting(undefined);
                clear();
              },
            });
          }}
        />
      )}
    </>
  );
}
