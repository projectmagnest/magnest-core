import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { Page } from '@/shared/ui';

/** Placeholder for Settings › Security until the second factor is built (CORE-AUTH-4). */
export function SecuritySettingsPage() {
  const { t } = useTranslation();
  return (
    <Page title={t('securitySettings.title')} description={t('securitySettings.comingSoon')}>
      <Link to="/">{t('securitySettings.home')}</Link>
    </Page>
  );
}
