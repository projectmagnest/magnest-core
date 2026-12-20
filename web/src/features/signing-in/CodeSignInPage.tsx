import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, Navigate, useLocation } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { ApiError } from '@/shared/api';
import { Alert, AuthWindow, Button, TextField } from '@/shared/ui';
import { useSignInWithCode, useSignedInUser, type CodeMethod } from './api';
import { KeyIcon, PhoneIcon } from './icons';
import { RECOVERY_CODE_PATH, SECOND_FACTOR_PATH, SIGN_IN_PATH, type SignInState } from './RequireSignedIn';
import { useSecondsLeft, waitUnit } from '@/shared/lib';
import styles from './SigningIn.module.css';

/** Errors shown at their place; anything else gets the generic message. */
const HANDLED = ['auth.wrong-code', 'auth.sign-in-expired', 'auth.too-many-attempts', 'auth.second-factor-unreadable'];

/**
 * The step after a right password when the second factor is on: a code from the authenticator app (CORE-AUTH-5) or,
 * for a lost phone, a recovery code (CORE-AUTH-6). Wrong codes are slowed down like wrong passwords (CORE-AUTH-2).
 * The server knows the account from a short-lived cookie; after 5 minutes it asks for the password again.
 */
export function CodeSignInPage({ method }: { method: CodeMethod }) {
  const { t } = useTranslation();
  const location = useLocation();
  const { data: user, isPending } = useSignedInUser();
  const { data: server } = useServerInfo();
  const signIn = useSignInWithCode(method);
  const [code, setCode] = useState('');
  const [missing, setMissing] = useState<string>();
  const [waitUntil, setWaitUntil] = useState<number>();
  const secondsLeft = useSecondsLeft(waitUntil);

  if (isPending) return null;
  const state = location.state as SignInState | null;
  if (user) return <Navigate to={state?.from ?? '/'} replace />;

  const app = method === 'app';

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!code.trim()) {
      setMissing(app ? t('signIn.errors.codeRequired') : t('signIn.errors.recoveryCodeRequired'));
      event.currentTarget.querySelector('input')?.focus();
      return;
    }
    signIn.mutate(code, {
      onError: (error) => {
        if (error instanceof ApiError && error.code === 'auth.too-many-attempts') {
          setWaitUntil(Date.now() + (error.retryAfterSeconds ?? 30) * 1000);
        }
        if (error instanceof ApiError && error.code === 'auth.wrong-code') setCode('');
      },
    });
  }

  const error = signIn.error ? (signIn.error instanceof ApiError && signIn.error.code) || 'generic' : undefined;
  const waiting = secondsLeft > 0;
  const wait = waitUnit(secondsLeft);
  const fieldError =
    missing ??
    (error === 'auth.wrong-code' && !waiting
      ? app
        ? t('signIn.errors.wrongCode')
        : t('signIn.errors.wrongRecoveryCode')
      : undefined);

  return (
    <AuthWindow
      icon={<span className={styles['icon']}>{app ? <PhoneIcon /> : <KeyIcon />}</span>}
      title={app ? t('signIn.secondFactor.title') : t('signIn.recoveryCode.title')}
      description={<p>{app ? t('signIn.secondFactor.description') : t('signIn.recoveryCode.description')}</p>}
      version={server?.serverVersion}
    >
      {error === 'auth.sign-in-expired' && (
        <Alert tone="danger">
          {t('signIn.errors.expired')}{' '}
          <Link to={SIGN_IN_PATH} state={state} className={styles['link']}>
            {t('signIn.secondFactor.backToSignIn')}
          </Link>
        </Alert>
      )}
      {error === 'auth.second-factor-unreadable' && (
        <Alert tone="danger">
          {t('signIn.errors.appCodeUnreadable')}{' '}
          <Link to={RECOVERY_CODE_PATH} state={state} className={styles['link']}>
            {t('signIn.secondFactor.useRecoveryCode')}
          </Link>
        </Alert>
      )}
      {error !== undefined && !HANDLED.includes(error) && <Alert tone="danger">{t('signIn.errors.generic')}</Alert>}
      <form className={styles['form']} onSubmit={submit} noValidate>
        <TextField
          label={app ? t('signIn.secondFactor.code') : t('signIn.recoveryCode.code')}
          error={fieldError}
          mono
          placeholder={app ? '123 456' : 'xxxx-xxxx'}
          autoComplete="one-time-code"
          inputMode={app ? 'numeric' : 'text'}
          autoCapitalize="none"
          spellCheck={false}
          autoFocus
          value={code}
          onChange={(event) => {
            setCode(event.target.value);
            setMissing(undefined);
          }}
        />
        <Button type="submit" block disabled={signIn.isPending || waiting}>
          {signIn.isPending ? t('signIn.secondFactor.checking') : t('signIn.secondFactor.submit')}
        </Button>
      </form>
      {waiting && (
        <Alert tone="warning">
          <p className={styles['alertTitle']}>{t('signIn.errors.tooManyTitle')}</p>
          <p className={styles['alertText']}>
            {wait.unit === 'seconds'
              ? t('signIn.errors.tooManyTextSeconds', { count: wait.count })
              : t('signIn.errors.tooManyTextMinutes', { count: wait.count })}
          </p>
        </Alert>
      )}
      {app ? (
        <p className={styles['muted']}>
          {t('signIn.secondFactor.lostPhone')}{' '}
          <Link to={RECOVERY_CODE_PATH} state={state} className={styles['link']}>
            {t('signIn.secondFactor.useRecoveryCode')}
          </Link>
        </p>
      ) : (
        <>
          <p className={styles['muted']}>{t('signIn.recoveryCode.noCodesLeft')}</p>
          <p className={styles['muted']}>
            <Link to={SECOND_FACTOR_PATH} state={state} className={styles['link']}>
              {t('signIn.recoveryCode.useApp')}
            </Link>
          </p>
        </>
      )}
      {app && (
        <p className={styles['muted']}>
          <Link to={SIGN_IN_PATH} state={state} className={styles['link']}>
            {t('signIn.secondFactor.backToSignIn')}
          </Link>
        </p>
      )}
    </AuthWindow>
  );
}
