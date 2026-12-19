import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { AuthWindow } from '@/shared/ui';
import { useSignedInUser } from './api';

/**
 * Placeholder until signing in is built (CORE-AUTH-1). Once setup is completed, the setup address leads here
 * (CORE-START-5). A signed-in browser goes on to the start page.
 */
export function SignInPage() {
  const { t } = useTranslation();
  const { data: user, isPending } = useSignedInUser();
  const { data: server } = useServerInfo();

  if (isPending) return null;
  if (user) return <Navigate to="/" replace />;
  return (
    <AuthWindow
      title={t('signIn.title')}
      description={<p>{t('signIn.comingSoon')}</p>}
      version={server?.serverVersion}
    />
  );
}
