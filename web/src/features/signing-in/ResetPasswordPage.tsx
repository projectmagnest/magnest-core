import { flushSync } from 'react-dom';
import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { ApiError } from '@/shared/api';
import { Alert, AuthWindow, Button, TextField } from '@/shared/ui';
import { useResetLink, useResetPassword } from './api';
import { ClockIcon } from './icons';
import { SIGN_IN_PATH, type SignInState } from './RequireSignedIn';
import styles from './SigningIn.module.css';

export const RESET_PASSWORD_PATH = '/reset-password/:token';

type Field = 'password' | 'repeat';

/**
 * Sets a new password with a reset link from an admin or the server command (CORE-AUTH-10, 12). The link works once
 * and for 24 hours; afterwards the user is signed out everywhere and signs in with the new password. The token stays
 * in this address; it is sent to the server only in request bodies.
 */
export function ResetPasswordPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { token = '' } = useParams();
  const { data: server } = useServerInfo();
  const link = useResetLink(token);
  const reset = useResetPassword();
  const [password, setPassword] = useState('');
  const [repeat, setRepeat] = useState('');
  const [errors, setErrors] = useState<Partial<Record<Field, string | undefined>>>({});

  if (link.isPending) return null;
  const used = reset.error instanceof ApiError && reset.error.code === 'users.link-invalid';
  if (link.data === null || used) {
    return (
      <AuthWindow
        icon={
          <span className={styles['warningIcon']}>
            <ClockIcon />
          </span>
        }
        title={t('resetPassword.expiredTitle')}
        description={<p>{t('resetPassword.expiredText')}</p>}
        version={server?.serverVersion}
      >
        <Button variant="secondary" block onClick={() => void navigate(SIGN_IN_PATH)}>
          {t('resetPassword.backToSignIn')}
        </Button>
      </AuthWindow>
    );
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const found: Partial<Record<Field, string | undefined>> = {};
    if (!password) found.password = t('resetPassword.errors.passwordRequired');
    else if (repeat !== password) found.repeat = t('resetPassword.errors.noMatch');
    const form = event.currentTarget;
    // On screen first (flushSync), then the focus: a frame later could still be before React renders the errors.
    flushSync(() => {
      setErrors(found);
    });
    if (found.password ?? found.repeat) {
      form.querySelector<HTMLInputElement>('[aria-invalid="true"]')?.focus();
      return;
    }
    reset.mutate(
      { token, newPassword: password },
      {
        onSuccess: () => {
          const state: SignInState = { passwordReset: true };
          void navigate(SIGN_IN_PATH, { replace: true, state });
        },
      },
    );
  }

  const info = link.data;
  const passwordInvalid = reset.error instanceof ApiError && reset.error.code === 'users.password-invalid';
  const failed = link.isError || (reset.isError && !passwordInvalid);
  const passwordError = errors.password ?? (passwordInvalid ? t('resetPassword.errors.passwordRequired') : undefined);

  return (
    <AuthWindow
      title={t('resetPassword.title')}
      description={
        info ? (
          <p>
            {t('resetPassword.description', { username: info.username })}
            {info.secondFactorEnabled && ` ${t('resetPassword.secondFactorStaysOn')}`}
          </p>
        ) : undefined
      }
      version={server?.serverVersion}
    >
      {failed && <Alert tone="danger">{t('resetPassword.errors.generic')}</Alert>}
      {info && (
        <form className={styles['form']} onSubmit={submit} noValidate>
          <TextField
            label={t('resetPassword.newPassword')}
            type="password"
            autoComplete="new-password"
            autoFocus
            error={passwordError}
            value={password}
            onChange={(event) => {
              setPassword(event.target.value);
              setErrors((current) => ({ ...current, password: undefined }));
            }}
          />
          <TextField
            label={t('resetPassword.repeatPassword')}
            type="password"
            autoComplete="new-password"
            error={errors.repeat}
            value={repeat}
            onChange={(event) => {
              setRepeat(event.target.value);
              setErrors((current) => ({ ...current, repeat: undefined }));
            }}
          />
          <Button type="submit" block disabled={reset.isPending}>
            {reset.isPending ? t('resetPassword.saving') : t('resetPassword.submit')}
          </Button>
        </form>
      )}
    </AuthWindow>
  );
}
