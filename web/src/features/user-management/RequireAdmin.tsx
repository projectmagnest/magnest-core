import { useTranslation } from 'react-i18next';
import { Link, Outlet } from 'react-router';
import { useSignedInUser } from '@/features/signing-in';
import { AppPage } from '@/shared/ui';

/**
 * Wraps the Admin pages inside the app shell. A Member who types their address sees "not found", as for any page that
 * does not exist for them; the server refuses the requests anyway (everything under the admin API is for admins only).
 */
export function RequireAdmin() {
  const { t } = useTranslation();
  const { data: user } = useSignedInUser();
  if (!user) return null;
  if (user.roles.includes('admin')) return <Outlet />;
  return (
    <AppPage title={t('notFound.title')} description={<p>{t('notFound.description')}</p>}>
      <Link to="/">{t('notFound.home')}</Link>
    </AppPage>
  );
}
