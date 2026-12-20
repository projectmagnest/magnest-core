import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useLocation, useNavigate } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { Alert, AuthWindow, Button } from '@/shared/ui';
import { useMarkNoticesSeen, useSignedInUser } from './api';
import type { SignInState } from './RequireSignedIn';
import { TURN_ON_PATH } from './SecuritySettingsPage';
import styles from './SigningIn.module.css';

/**
 * Shown once, right after signing in, when the account was changed by someone else: the password was reset
 * (CORE-AUTH-10) or an admin turned the second factor off (CORE-AUTH-12, later CORE-USER-8). The notices are marked
 * seen as soon as the page shows them; the page keeps its own copy.
 */
export function AccountNoticePage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const location = useLocation();
  const { data: user } = useSignedInUser();
  const { data: server } = useServerInfo();
  const [notices] = useState(() => user?.notices ?? []);
  const { mutate: markSeen } = useMarkNoticesSeen();

  useEffect(() => {
    if (notices.length > 0) markSeen(notices.map((notice) => notice.id));
  }, [notices, markSeen]);

  if (!user || notices.length === 0) return <Navigate to="/" replace />;

  const from = (location.state as SignInState | null)?.from ?? '/';
  const offerSecondFactor = !user.secondFactorEnabled && notices.some((notice) => notice.kind === 'second-factor-off');
  const kinds = [...new Set(notices.map((notice) => notice.kind))];

  return (
    <AuthWindow
      title={t('accountNotice.title')}
      description={<p>{t('accountNotice.description')}</p>}
      version={server?.serverVersion}
    >
      <div className={styles['notices']}>
        {kinds.map((kind) =>
          kind === 'password-reset' ? (
            <Alert key={kind} tone="info" title={t('accountNotice.passwordResetTitle')}>
              <p>{t('accountNotice.passwordResetText')}</p>
            </Alert>
          ) : (
            <Alert key={kind} tone="info" title={t('accountNotice.secondFactorOffTitle')}>
              <p>{t('accountNotice.secondFactorOffText')}</p>
            </Alert>
          ),
        )}
      </div>
      <div className={styles['actions']}>
        {offerSecondFactor && (
          <Button block onClick={() => void navigate(TURN_ON_PATH, { replace: true })}>
            {t('accountNotice.turnOn')}
          </Button>
        )}
        <Button
          block
          variant={offerSecondFactor ? 'quiet' : 'primary'}
          onClick={() => void navigate(from, { replace: true })}
        >
          {t('accountNotice.continue')}
        </Button>
      </div>
      <p className={styles['muted']}>{t('accountNotice.shownOnce')}</p>
    </AuthWindow>
  );
}
