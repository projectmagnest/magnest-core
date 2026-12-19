import { useTranslation } from 'react-i18next';
import { Navigate, Outlet, useLocation } from 'react-router';
import { Alert, Page } from '@/shared/ui';
import { useSetupStatus } from './api';
import { HttpsRequiredPage } from './HttpsRequiredPage';

export const SETUP_PATH = '/setup';

/**
 * Wraps every route of the web app:
 * - a public server opened over plain HTTP shows only how to switch to HTTPS (CORE-START-6);
 * - while no admin exists, every address leads to the setup page (CORE-START-3);
 * - once setup is completed, the setup page itself moves on (see SetupPage), because only it knows whether this
 *   browser just completed it.
 */
export function SetupGate() {
  const { t } = useTranslation();
  const { data: status, isPending, isError } = useSetupStatus();
  const { pathname } = useLocation();

  if (isPending) return null;
  if (isError) {
    return (
      <Page title={t('app.unreachableTitle')}>
        <Alert tone="danger">{t('app.unreachable')}</Alert>
      </Page>
    );
  }
  if (status.httpsRequired) return <HttpsRequiredPage />;
  if (status.open && pathname !== SETUP_PATH) return <Navigate to={SETUP_PATH} replace />;
  return <Outlet />;
}
