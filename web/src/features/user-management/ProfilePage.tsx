import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { ApiError, type Schemas } from '@/shared/api';
import { useSecondsLeft } from '@/shared/lib';
import { Alert, AppPage, Button, Card, TextField } from '@/shared/ui';
import { useChangeDisplayName, useChangeEmail, useProfile } from './api';
import styles from './UserManagement.module.css';

export const PROFILE_PATH = '/settings/profile';

/**
 * Settings › Profile (CORE-USER-11): the username read-only, the display name at any time, and the email address,
 * which asks for the password when it is added, changed or removed.
 */
export function ProfilePage() {
  const { t } = useTranslation();
  const profile = useProfile();
  return (
    <AppPage title={t('profile.title')} description={<p>{t('profile.description')}</p>}>
      {profile.isError && <Alert tone="danger">{t('profile.loadFailed')}</Alert>}
      {profile.data && (
        <>
          <NameCard profile={profile.data} />
          <EmailCard profile={profile.data} />
        </>
      )}
    </AppPage>
  );
}

function NameCard({ profile }: { profile: Schemas['Profile'] }) {
  const { t } = useTranslation();
  const change = useChangeDisplayName();
  const [name, setName] = useState(profile.displayName);
  const [saved, setSaved] = useState(false);
  const invalid = change.error instanceof ApiError && change.error.code === 'users.display-name-invalid';
  const empty = !name.trim();

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (empty) return;
    change.mutate(name, {
      onSuccess: (changed) => {
        setName(changed.displayName);
        setSaved(true);
      },
    });
  }

  return (
    <Card title={t('profile.profile')}>
      {saved && <Alert tone="success">{t('profile.nameSaved')}</Alert>}
      {change.isError && !invalid && <Alert tone="danger">{t('profile.failed')}</Alert>}
      <form className={styles['dialogForm']} onSubmit={submit} noValidate>
        <div className={styles['readOnly']}>
          <span className={styles['readOnlyLabel']}>{t('profile.username')}</span>
          <span className={styles['readOnlyValue']}>{profile.username}</span>
          <span className={styles['small']}>{t('profile.usernameHint')}</span>
        </div>
        <TextField
          label={t('profile.displayName')}
          autoComplete="name"
          maxLength={100}
          value={name}
          hint={t('profile.displayNameHint')}
          error={empty || invalid ? t('profile.displayNameRequired') : undefined}
          onChange={(event) => {
            setName(event.target.value);
            setSaved(false);
            change.reset();
          }}
        />
        <Button
          type="submit"
          variant="secondary"
          className={styles['start']}
          disabled={change.isPending || empty || name.trim() === profile.displayName}
        >
          {t('profile.save')}
        </Button>
      </form>
    </Card>
  );
}

/** Email address: saving or removing it needs the current password; wrong ones are counted by the server. */
function EmailCard({ profile }: { profile: Schemas['Profile'] }) {
  const { t } = useTranslation();
  const change = useChangeEmail();
  const [email, setEmail] = useState(profile.email ?? '');
  const [password, setPassword] = useState('');
  const [passwordMissing, setPasswordMissing] = useState(false);
  const [waitUntil, setWaitUntil] = useState<number>();
  const secondsLeft = useSecondsLeft(waitUntil);
  const changed = email.trim() !== (profile.email ?? '');
  const waiting = secondsLeft > 0;
  const code = change.error instanceof ApiError ? change.error.code : change.error ? 'generic' : undefined;
  const shown = waiting ? undefined : code;

  function save(newEmail: string | null) {
    if (!password) {
      setPasswordMissing(true);
      return;
    }
    change.mutate(
      { email: newEmail, password },
      {
        onSuccess: (changed) => {
          setEmail(changed.email ?? '');
          setPassword('');
        },
        onError: (error) => {
          if (error instanceof ApiError && error.code === 'auth.too-many-attempts') {
            setWaitUntil(Date.now() + (error.retryAfterSeconds ?? 30) * 1000);
          }
        },
      },
    );
  }

  return (
    <Card title={t('profile.email')}>
      <p className={styles['muted']}>{t('profile.emailText')}</p>
      {change.isSuccess && (
        <Alert tone="success">{change.data.email ? t('profile.emailSaved') : t('profile.emailRemoved')}</Alert>
      )}
      {waiting && <Alert tone="warning">{t('profile.tooMany', { count: secondsLeft })}</Alert>}
      {shown &&
        !['users.wrong-password', 'users.email-invalid', 'users.email-taken', 'auth.too-many-attempts'].includes(
          shown,
        ) && <Alert tone="danger">{t('profile.failed')}</Alert>}
      <form
        className={styles['dialogForm']}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          save(email.trim() || null);
        }}
      >
        <TextField
          label={t('profile.emailAddress')}
          type="email"
          autoComplete="email"
          value={email}
          error={
            shown === 'users.email-invalid'
              ? t('profile.emailInvalid')
              : shown === 'users.email-taken'
                ? t('profile.emailTaken')
                : undefined
          }
          onChange={(event) => {
            setEmail(event.target.value);
            change.reset();
          }}
        />
        {(changed || profile.email) && (
          <TextField
            label={t('profile.currentPassword')}
            type="password"
            autoComplete="current-password"
            value={password}
            hint={changed ? t('profile.passwordHintChanged') : t('profile.passwordHintRemove')}
            error={
              passwordMissing
                ? t('profile.passwordRequired')
                : shown === 'users.wrong-password'
                  ? t('profile.wrongPassword')
                  : undefined
            }
            onChange={(event) => {
              setPassword(event.target.value);
              setPasswordMissing(false);
              change.reset();
            }}
          />
        )}
        <div className={styles['formButtons']}>
          <Button type="submit" variant="secondary" disabled={change.isPending || waiting || !changed}>
            {t('profile.saveEmail')}
          </Button>
          {profile.email && (
            <Button
              type="button"
              variant="quiet"
              disabled={change.isPending || waiting}
              onClick={() => {
                save(null);
              }}
            >
              {t('profile.removeEmail')}
            </Button>
          )}
        </div>
      </form>
    </Card>
  );
}
