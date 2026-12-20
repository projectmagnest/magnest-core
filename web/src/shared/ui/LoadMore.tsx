import { useEffect, useEffectEvent, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from './Button';
import styles from './LoadMore.module.css';

interface LoadMoreProps {
  hasMore: boolean;
  loading: boolean;
  failed?: boolean;
  onLoadMore: () => void;
  /** Items shown so far, announced to screen readers when it grows. */
  shown: number;
}

/**
 * End of a list loaded in parts: loads the next part a little before the end scrolls into view, and always offers a
 * "Show more" button for keyboards, screen readers and browsers without IntersectionObserver. After a failure the
 * message says so and the button reads "Try again".
 */
export function LoadMore({ hasMore, loading, failed = false, onLoadMore, shown }: LoadMoreProps) {
  const { t } = useTranslation();
  const sentinel = useRef<HTMLDivElement>(null);
  const load = useEffectEvent(() => {
    onLoadMore();
  });

  useEffect(() => {
    const element = sentinel.current;
    // After a failure the user decides when to try again, so a visible end does not retry in a loop.
    if (!element || !hasMore || loading || failed || typeof IntersectionObserver === 'undefined') return;
    // Recreated after every load: if the end is still visible (short page, tall screen), it fires again at once.
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) load();
      },
      { rootMargin: '400px 0px' },
    );
    observer.observe(element);
    return () => {
      observer.disconnect();
    };
  }, [hasMore, loading, failed]);

  return (
    <div className={styles['loadMore']}>
      <div ref={sentinel} aria-hidden="true" />
      <p className={styles['status']} aria-live="polite">
        {loading ? t('paging.loading') : t('paging.shown', { count: shown })}
      </p>
      {failed && (
        <p className={styles['failed']} role="alert">
          {t('paging.failed')}
        </p>
      )}
      {hasMore && (
        <Button variant="secondary" size="small" onClick={onLoadMore} disabled={loading}>
          {loading ? t('paging.loading') : failed ? t('paging.tryAgain') : t('paging.showMore')}
        </Button>
      )}
    </div>
  );
}
