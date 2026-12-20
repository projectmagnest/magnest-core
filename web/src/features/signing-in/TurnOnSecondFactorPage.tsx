import { useQuery } from '@tanstack/react-query';
import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { ApiError, api, unwrap } from '@/shared/api';
import { Alert, AppPage, Button, TextField } from '@/shared/ui';
import { secondFactorQueryKey, useConfirmSecondFactor, useSecondFactor, useSignedInUser } from './api';
import { useCopy } from '@/shared/lib';
import { QrCode } from './QrCode';
import { RecoveryCodesView } from './RecoveryCodesView';
import { SECURITY_PATH } from './SecuritySettingsPage';
import { useSecondsLeft } from '@/shared/lib';
import styles from './SecuritySettings.module.css';

/** "JBSWY3DPEHPK3PXP" → "JBSW Y3DP EHPK 3PXP", easier to type into an app. */
function groupsOfFour(secret: string): string {
  return secret.replace(/(.{4})(?=.)/g, '$1 ');
}

/**
 * Adding an authenticator app (CORE-AUTH-4): scan the QR code or type the key, then a first code turns it on. Then
 * the 10 recovery codes are shown once (CORE-AUTH-6). Opening the page makes a new secret, which works only after a
 * right code; leaving without one changes nothing.
 */
export function TurnOnSecondFactorPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { data: user } = useSignedInUser();
  const status = useSecondFactor();
  const off = status.data?.enabled === false;
  // A POST, but read like data: one new secret each time the page opens, never again on focus or retry.
  const setup = useQuery({
    queryKey: [...secondFactorQueryKey, 'setup'],
    queryFn: async () => unwrap(await api.POST('/api/v1/auth/second-factor/setup')),
    enabled: off,
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
    refetchOnWindowFocus: false,
  });
  const confirm = useConfirmSecondFactor();
  const { copied, copy } = useCopy();
  const [code, setCode] = useState('');
  const [missing, setMissing] = useState(false);
  const [waitUntil, setWaitUntil] = useState<number>();
  const secondsLeft = useSecondsLeft(waitUntil);

  if (confirm.data && user) {
    return (
      <RecoveryCodesView
        codes={confirm.data.codes}
        username={user.username}
        onDone={() => void navigate(SECURITY_PATH, { replace: true })}
      />
    );
  }

  const back = () => void navigate(SECURITY_PATH);
  if (status.data?.enabled) {
    return (
      <AppPage title={t('turnOn.title')}>
        <Alert tone="success">{t('turnOn.alreadyOn')}</Alert>
        <Button variant="secondary" className={styles['start']} onClick={back}>
          {t('turnOn.backToSecurity')}
        </Button>
      </AppPage>
    );
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!code.trim()) {
      setMissing(true);
      event.currentTarget.querySelector('input')?.focus();
      return;
    }
    confirm.mutate(code, {
      onError: (error) => {
        if (error instanceof ApiError && error.code === 'auth.too-many-attempts') {
          setWaitUntil(Date.now() + (error.retryAfterSeconds ?? 30) * 1000);
        }
      },
    });
  }

  const errorCode = confirm.error instanceof ApiError ? confirm.error.code : undefined;
  const waiting = secondsLeft > 0;
  const fieldError = missing
    ? t('signIn.errors.codeRequired')
    : errorCode === 'auth.wrong-code' && !waiting
      ? t('signIn.errors.wrongCode')
      : undefined;
  const unreadable = errorCode === 'auth.second-factor-unreadable';
  const failed =
    status.isError || setup.isError || (confirm.isError && errorCode !== 'auth.wrong-code' && !unreadable && !waiting);

  function startAgain() {
    confirm.reset();
    setCode('');
    void setup.refetch();
  }

  return (
    <AppPage title={t('turnOn.title')} description={<p>{t('turnOn.description')}</p>}>
      {failed && <Alert tone="danger">{t('security.errors.generic')}</Alert>}
      {unreadable && (
        <Alert tone="danger">
          {t('turnOn.setupUnreadable')}{' '}
          <Button variant="quiet" size="small" onClick={startAgain}>
            {t('turnOn.startAgain')}
          </Button>
        </Alert>
      )}
      {waiting && <Alert tone="warning">{t('security.errors.tooMany', { count: secondsLeft })}</Alert>}
      <section className={styles['steps']} aria-label={t('turnOn.title')}>
        <div className={styles['stepHeader']}>
          <span className={styles['stepNumber']}>1</span>
          <h2>{t('turnOn.scanTitle')}</h2>
        </div>
        {setup.data && (
          <div className={styles['scan']}>
            <QrCode value={setup.data.otpauthUri} label={t('turnOn.qrLabel')} />
            <div className={styles['scanText']}>
              <p>{t('turnOn.scanText')}</p>
              <p className={styles['muted']}>{t('turnOn.cantScan')}</p>
              <div className={styles['key']}>
                <code data-testid="totp-key">{groupsOfFour(setup.data.secret)}</code>
                <Button variant="quiet" size="small" onClick={() => void copy(setup.data.secret)}>
                  {copied ? t('turnOn.copied') : t('turnOn.copy')}
                </Button>
              </div>
            </div>
          </div>
        )}
        <div className={styles['divider']} aria-hidden="true" />
        <div className={styles['stepHeader']}>
          <span className={styles['stepNumber']}>2</span>
          <h2>{t('turnOn.codeTitle')}</h2>
        </div>
        <form className={styles['codeForm']} onSubmit={submit} noValidate>
          <TextField
            label={t('turnOn.code')}
            error={fieldError}
            mono
            placeholder="123 456"
            autoComplete="one-time-code"
            inputMode="numeric"
            value={code}
            onChange={(event) => {
              setCode(event.target.value);
              setMissing(false);
            }}
          />
          <div className={styles['actions']}>
            <Button type="submit" disabled={!setup.data || confirm.isPending || waiting}>
              {t('turnOn.submit')}
            </Button>
            <Button variant="quiet" onClick={back}>
              {t('turnOn.cancel')}
            </Button>
          </div>
        </form>
        <p className={styles['muted']}>{t('turnOn.onlyAfterCode')}</p>
      </section>
    </AppPage>
  );
}
