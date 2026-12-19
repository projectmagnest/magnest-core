import { useTranslation } from 'react-i18next';
import { Navigate, useNavigate } from 'react-router';
import { ServerFacts, useServerInfo } from '@/features/server-info';
import { useSignOut, useSignedInUser } from '@/features/signing-in';
import { Alert, Button, Page } from '@/shared/ui';
import styles from './HomePage.module.css';

/**
 * Start page for a signed-in user until the library exists. Admins of a home server opened over plain HTTP see that
 * passwords are sent unencrypted (CORE-START-6); this banner moves to Admin › Users with user management.
 */
export function HomePage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { data: user, isPending } = useSignedInUser();
  const { data: server } = useServerInfo();
  const signOut = useSignOut();

  if (isPending) return null;
  if (!user) return <Navigate to="/sign-in" replace />;

  const isAdmin = user.roles.includes('admin');
  const unencrypted = isAdmin && server?.installationType === 'home' && !user.secureConnection;

  return (
    <Page title={t('home.title', { name: user.displayName })} description={t('home.description')}>
      {unencrypted && (
        <Alert tone="warning">
          <span className={styles['bannerTitle']}>{t('home.httpBannerTitle')}</span> {t('home.httpBanner')}
        </Alert>
      )}
      {server && <ServerFacts info={server} />}
      {signOut.isError && <Alert tone="danger">{t('home.signOutFailed')}</Alert>}
      <div>
        <Button
          variant="secondary"
          disabled={signOut.isPending}
          onClick={() => {
            signOut.mutate(undefined, { onSuccess: () => void navigate('/sign-in', { replace: true }) });
          }}
        >
          {t('home.signOut')}
        </Button>
      </div>
    </Page>
  );
}
