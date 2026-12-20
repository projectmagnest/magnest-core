import { useEffect, useRef, useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useLocation, useNavigate } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { ApiError } from '@/shared/api';
import { Alert, AuthWindow, Button, TextField } from '@/shared/ui';
import { useSignIn, useSignedInUser } from './api';
import { SECOND_FACTOR_PATH, type SignInState } from './RequireSignedIn';
import { useSecondsLeft, waitUnit } from '@/shared/lib';
import styles from './SigningIn.module.css';

type Field = 'login' | 'password';

/**
 * Sign in with a username or email address and a password (CORE-AUTH-1). After wrong attempts the server asks to
 * wait (CORE-AUTH-2); the page counts down and keeps the button off until then. With a second factor on, a right
 * password leads to the code step (CORE-AUTH-5). A signed-in browser goes on to the page it asked for, or the library.
 */
export function SignInPage() {
  const { t } = useTranslation();
  const location = useLocation();
  const navigate = useNavigate();
  const { data: user, isPending } = useSignedInUser();
  const { data: server } = useServerInfo();
  const signIn = useSignIn();
  const [login, setLogin] = useState('');
  const [password, setPassword] = useState('');
  const [missing, setMissing] = useState<Partial<Record<Field, string | undefined>>>({});
  const [waitUntil, setWaitUntil] = useState<number>();
  const secondsLeft = useSecondsLeft(waitUntil);

  const formRef = useRef<HTMLFormElement>(null);
  const [failedSubmits, setFailedSubmits] = useState(0);
  useEffect(() => {
    if (failedSubmits === 0) return;
    formRef.current?.querySelector<HTMLInputElement>('[aria-invalid="true"]')?.focus();
  }, [failedSubmits]);

  if (isPending) return null;
  if (user) {
    const from = (location.state as SignInState | null)?.from;
    return <Navigate to={from ?? '/'} replace />;
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const empty: Partial<Record<Field, string | undefined>> = {};
    if (!login.trim()) empty.login = t('signIn.errors.loginRequired');
    if (!password) empty.password = t('signIn.errors.passwordRequired');
    setMissing(empty);
    if (empty.login ?? empty.password) {
      setFailedSubmits((count) => count + 1);
      return;
    }
    signIn.mutate(
      { login, password },
      {
        onSuccess: (result) => {
          const state = location.state as SignInState | null;
          if (result.status === 'second-factor-required') void navigate(SECOND_FACTOR_PATH, { state });
        },
        onError: (error) => {
          if (error instanceof ApiError && error.code === 'auth.too-many-attempts') {
            setWaitUntil(Date.now() + (error.retryAfterSeconds ?? 30) * 1000);
          }
          if (error instanceof ApiError && error.code === 'auth.wrong-login') setPassword('');
        },
      },
    );
  }

  const error = signIn.error;
  const waiting = secondsLeft > 0;
  const wrongLogin = error instanceof ApiError && error.code === 'auth.wrong-login';
  const otherError = error && !wrongLogin && !(error instanceof ApiError && error.code === 'auth.too-many-attempts');
  const wait = waitUnit(secondsLeft);
  const passwordReset = (location.state as SignInState | null)?.passwordReset === true;

  return (
    <AuthWindow
      title={t('signIn.title')}
      description={<p>{t('signIn.description')}</p>}
      version={server?.serverVersion}
    >
      {wrongLogin && !waiting && (
        <Alert tone="danger">
          <p className={styles['alertTitle']}>{t('signIn.errors.wrongLoginTitle')}</p>
          <p className={styles['alertText']}>{t('signIn.errors.wrongLoginText')}</p>
        </Alert>
      )}
      {otherError && <Alert tone="danger">{t('signIn.errors.generic')}</Alert>}
      {passwordReset && !error && <Alert tone="success">{t('signIn.passwordSaved')}</Alert>}
      <form ref={formRef} className={styles['form']} onSubmit={submit} noValidate>
        <TextField
          label={t('signIn.login')}
          error={missing.login}
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          value={login}
          onChange={(event) => {
            setLogin(event.target.value);
            setMissing((current) => ({ ...current, login: undefined }));
          }}
        />
        <TextField
          label={t('signIn.password')}
          error={missing.password}
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => {
            setPassword(event.target.value);
            setMissing((current) => ({ ...current, password: undefined }));
          }}
        />
        <Button type="submit" block disabled={signIn.isPending || waiting}>
          {signIn.isPending ? t('signIn.signingIn') : t('signIn.submit')}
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
      <p className={styles['muted']}>{t('signIn.invitationHint')}</p>
    </AuthWindow>
  );
}
