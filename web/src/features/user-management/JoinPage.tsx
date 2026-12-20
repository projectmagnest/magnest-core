import { flushSync } from 'react-dom';
import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link, useNavigate, useParams } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { SIGN_IN_PATH, useSignedInUser, useSignOut } from '@/features/signing-in';
import { ApiError, type Schemas } from '@/shared/api';
import { Alert, AuthWindow, Button, TextField } from '@/shared/ui';
import { useInvitation, useJoin } from './api';
import { LinkOffIcon } from './icons';
import styles from './UserManagement.module.css';

export const JOIN_PATH = '/join/:token';

type Field = 'username' | 'displayName' | 'password' | 'email';
type Errors = Partial<Record<Field, string | undefined>>;

/** Which fields a server error code is about, and the text for each. */
function useServerErrors() {
  const { t } = useTranslation();
  const byCode: Record<string, Errors> = {
    'users.username-invalid': { username: t('join.errors.usernameInvalid') },
    'users.username-taken': { username: t('join.errors.usernameTaken') },
    'users.email-taken': { email: t('join.errors.emailTaken') },
    'users.username-and-email-taken': { username: t('join.errors.usernameTaken'), email: t('join.errors.emailTaken') },
    'users.display-name-invalid': { displayName: t('join.errors.displayNameInvalid') },
    'users.password-invalid': { password: t('join.errors.passwordRequired') },
    'users.email-invalid': { email: t('join.errors.emailInvalid') },
  };
  return (error: Error | null): Errors | undefined =>
    error instanceof ApiError && error.code ? byCode[error.code] : undefined;
}

/**
 * Join Magnest (CORE-USER-2): the invited person creates their own account from the invitation link and is signed in
 * as a Member at once. The link works once; a used, expired or cancelled one shows why. A browser that is signed in
 * already is told so and can sign out first, so that nobody joins by accident with someone else's session open.
 */
export function JoinPage() {
  const { t } = useTranslation();
  const { token = '' } = useParams();
  const { data: server } = useServerInfo();
  const invitation = useInvitation(token);
  const { data: user, isPending: userPending } = useSignedInUser();
  const join = useJoin();

  if (invitation.isPending || userPending) return null;
  const used = join.error instanceof ApiError && join.error.code === 'users.invitation-invalid';
  if (invitation.data === null || used) return <InvitationInvalid version={server?.serverVersion} />;

  const invitedBy = invitation.data?.invitedBy;
  return (
    <AuthWindow
      title={t('join.title')}
      description={invitedBy ? <p>{t('join.description', { name: invitedBy })}</p> : undefined}
      version={server?.serverVersion}
    >
      {invitation.isError && <Alert tone="danger">{t('join.errors.generic')}</Alert>}
      {invitedBy &&
        (user && !join.isSuccess ? (
          <SignedInAlready name={user.displayName} />
        ) : (
          <JoinForm token={token} join={join} />
        ))}
    </AuthWindow>
  );
}

function JoinForm({ token, join }: { token: string; join: ReturnType<typeof useJoin> }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const serverErrors = useServerErrors();
  const [form, setForm] = useState({ username: '', displayName: '', password: '', email: '' });
  const [errors, setErrors] = useState<Errors>({});

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const found: Errors = {};
    if (!form.username.trim()) found.username = t('join.errors.usernameRequired');
    else if (form.username.includes('@')) found.username = t('join.errors.usernameInvalid');
    if (!form.displayName.trim()) found.displayName = t('join.errors.displayNameRequired');
    if (!form.password) found.password = t('join.errors.passwordRequired');
    const formElement = event.currentTarget;
    // The errors are put on screen first (flushSync), then the first invalid field gets the focus. Waiting for a
    // frame instead could come before React renders them, and the focus would stay on the button.
    const showErrors = (shown: Errors) => {
      flushSync(() => {
        setErrors(shown);
      });
      formElement.querySelector<HTMLInputElement>('[aria-invalid="true"]')?.focus();
    };
    if (Object.values(found).some(Boolean)) {
      showErrors(found);
      return;
    }
    setErrors(found);
    const request: Schemas['JoinRequest'] = {
      token,
      username: form.username.trim(),
      displayName: form.displayName.trim(),
      password: form.password,
      email: form.email.trim() || null,
    };
    join.mutate(request, {
      onSuccess: () => void navigate('/', { replace: true }),
      onError: (error) => {
        const fields = serverErrors(error);
        if (fields) showErrors(fields);
      },
    });
  }

  function field(name: Field) {
    return {
      value: form[name],
      error: errors[name],
      onChange: (event: React.ChangeEvent<HTMLInputElement>) => {
        setForm((current) => ({ ...current, [name]: event.target.value }));
        setErrors((current) => ({ ...current, [name]: undefined }));
      },
    };
  }

  const generic = join.isError && !serverErrors(join.error);
  return (
    <>
      {generic && <Alert tone="danger">{t('join.errors.generic')}</Alert>}
      <form className={styles['form']} onSubmit={submit} noValidate>
        <TextField
          label={t('join.username')}
          hint={t('join.usernameHint')}
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          autoFocus
          {...field('username')}
        />
        <TextField
          label={t('join.displayName')}
          hint={t('join.displayNameHint')}
          autoComplete="name"
          {...field('displayName')}
        />
        <TextField label={t('join.password')} type="password" autoComplete="new-password" {...field('password')} />
        <TextField
          label={t('join.email')}
          hint={t('join.emailHint')}
          type="email"
          autoComplete="email"
          {...field('email')}
        />
        <Button type="submit" block disabled={join.isPending}>
          {join.isPending ? t('join.creating') : t('join.submit')}
        </Button>
      </form>
      <p className={styles['footerLink']}>
        {t('join.haveAccount')} <Link to={SIGN_IN_PATH}>{t('join.signIn')}</Link>
      </p>
    </>
  );
}

/** Someone is signed in in this browser: joining would replace their session, so they sign out first. */
function SignedInAlready({ name }: { name: string }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const signOut = useSignOut();
  return (
    <>
      <Alert tone="info">{t('join.signedIn', { name })}</Alert>
      {signOut.isError && <Alert tone="danger">{t('shell.signOutFailed')}</Alert>}
      <Button
        block
        disabled={signOut.isPending}
        onClick={() => {
          signOut.mutate();
        }}
      >
        {t('join.signOutFirst')}
      </Button>
      <Button variant="secondary" block onClick={() => void navigate('/')}>
        {t('join.backToLibrary')}
      </Button>
    </>
  );
}

function InvitationInvalid({ version }: { version: string | undefined }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  return (
    <AuthWindow
      icon={
        <span className={styles['stateIcon']}>
          <LinkOffIcon />
        </span>
      }
      title={t('join.invalidTitle')}
      description={<p>{t('join.invalidText')}</p>}
      version={version}
    >
      <Button variant="secondary" block onClick={() => void navigate(SIGN_IN_PATH)}>
        {t('join.goToSignIn')}
      </Button>
    </AuthWindow>
  );
}
