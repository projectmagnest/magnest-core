import { useEffect, useRef, useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { ApiError, type Schemas } from '@/shared/api';
import { Alert, AuthWindow, Button, TextField } from '@/shared/ui';
import { PROTECT_ACCOUNT_PATH, useCreateFirstAdmin, useSetupStatus } from './api';
import styles from './FirstStart.module.css';

type Field = 'setupCode' | 'username' | 'displayName' | 'password' | 'email';
type FieldErrors = Partial<Record<Field, string>>;

const EMPTY_FORM: Record<Field, string> = { setupCode: '', username: '', displayName: '', password: '', email: '' };

/** Problem codes that belong to one field of the form; everything else is shown above it. */
const FIELD_OF_CODE: Record<string, Field> = {
  'setup.wrong-code': 'setupCode',
  'users.username-invalid': 'username',
  'users.display-name-invalid': 'displayName',
  'users.password-invalid': 'password',
  'users.email-invalid': 'email',
};

/**
 * The setup page: creates the first admin (CORE-START-3), with the setup code on a public server (CORE-START-4).
 * Once setup is closed, it leads on: to the second factor recommendation or to sign in (CORE-START-5).
 */
export function SetupPage() {
  const { t } = useTranslation();
  const { data: status } = useSetupStatus();
  const { data: server } = useServerInfo();
  const createAdmin = useCreateFirstAdmin();
  const [form, setForm] = useState(EMPTY_FORM);
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const codeRequired = status?.setupCodeRequired ?? false;

  // After a failed submit, move to the problem: the first invalid field, or the error above the form. On small
  // screens it may be out of view, and screen readers learn where to go on.
  const formRef = useRef<HTMLFormElement>(null);
  const formErrorRef = useRef<HTMLDivElement>(null);
  const [failedSubmits, setFailedSubmits] = useState(0);
  useEffect(() => {
    if (failedSubmits === 0) return;
    const invalid = formRef.current?.querySelector<HTMLInputElement>('[aria-invalid="true"]');
    if (invalid) invalid.focus();
    else formErrorRef.current?.scrollIntoView({ block: 'nearest' });
  }, [failedSubmits]);

  const serverErrorText: Record<Field, string> = {
    setupCode: t('setup.errors.wrongCode'),
    username: t('setup.errors.usernameInvalid'),
    displayName: t('setup.errors.displayNameInvalid'),
    password: t('setup.errors.passwordRequired'),
    email: t('setup.errors.emailInvalid'),
  };

  function update(field: Field, value: string) {
    setForm((current) => ({ ...current, [field]: value }));
    setFieldErrors((current) => ({ ...current, [field]: undefined }));
  }

  function missingFields(): FieldErrors {
    const missing: FieldErrors = {};
    if (codeRequired && !form.setupCode.trim()) missing.setupCode = t('setup.errors.codeRequired');
    if (!form.username.trim()) missing.username = t('setup.errors.usernameRequired');
    if (!form.displayName.trim()) missing.displayName = t('setup.errors.displayNameRequired');
    if (!form.password) missing.password = t('setup.errors.passwordRequired');
    return missing;
  }

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const missing = missingFields();
    setFieldErrors(missing);
    if (Object.keys(missing).length > 0) {
      setFailedSubmits((count) => count + 1);
      return;
    }
    const request: Schemas['CreateFirstAdminRequest'] = {
      username: form.username,
      displayName: form.displayName,
      password: form.password,
      ...(codeRequired ? { setupCode: form.setupCode } : {}),
      ...(form.email.trim() ? { email: form.email } : {}),
    };
    createAdmin.mutate(request, {
      onError: (error) => {
        const field = error instanceof ApiError && error.code ? FIELD_OF_CODE[error.code] : undefined;
        if (field) setFieldErrors({ [field]: serverErrorText[field] });
        setFailedSubmits((count) => count + 1);
      },
    });
  }

  // Closed setup: this browser just created the admin (pending or done in the same render as the status change), or
  // the admin existed before, and the setup address leads to sign in (CORE-START-5).
  if (status && !status.open) {
    const createdHere = createAdmin.isPending || createAdmin.isSuccess;
    return <Navigate to={createdHere ? PROTECT_ACCOUNT_PATH : '/sign-in'} replace />;
  }

  const error = createAdmin.error;
  const formError = error && !(error instanceof ApiError && error.code && FIELD_OF_CODE[error.code]);

  return (
    <AuthWindow
      eyebrow={t('setup.eyebrow')}
      title={t('setup.title')}
      description={<p>{codeRequired ? t('setup.descriptionPublic') : t('setup.descriptionHome')}</p>}
      version={server?.serverVersion}
    >
      {formError && (
        <div ref={formErrorRef}>
          <FormError error={error} />
        </div>
      )}
      <form ref={formRef} className={styles['form']} onSubmit={submit} noValidate>
        {codeRequired && (
          <>
            <TextField
              label={t('setup.code')}
              hint={t('setup.codeHint')}
              error={fieldErrors.setupCode}
              mono
              placeholder="XXXX-XXXX-XXXX"
              autoComplete="one-time-code"
              autoCapitalize="characters"
              spellCheck={false}
              value={form.setupCode}
              onChange={(event) => {
                update('setupCode', event.target.value);
              }}
            />
            <div className={styles['divider']} />
          </>
        )}
        <TextField
          label={t('setup.username')}
          hint={t('setup.usernameHint')}
          error={fieldErrors.username}
          placeholder={t('setup.usernamePlaceholder')}
          autoComplete="username"
          autoCapitalize="none"
          spellCheck={false}
          value={form.username}
          onChange={(event) => {
            update('username', event.target.value);
          }}
        />
        <TextField
          label={t('setup.displayName')}
          hint={t('setup.displayNameHint')}
          error={fieldErrors.displayName}
          placeholder={t('setup.displayNamePlaceholder')}
          autoComplete="name"
          value={form.displayName}
          onChange={(event) => {
            update('displayName', event.target.value);
          }}
        />
        <TextField
          label={t('setup.password')}
          error={fieldErrors.password}
          type="password"
          autoComplete="new-password"
          value={form.password}
          onChange={(event) => {
            update('password', event.target.value);
          }}
        />
        <TextField
          label={t('setup.email')}
          hint={t('setup.emailHint')}
          error={fieldErrors.email}
          type="email"
          placeholder={t('setup.emailPlaceholder')}
          autoComplete="email"
          value={form.email}
          onChange={(event) => {
            update('email', event.target.value);
          }}
        />
        <Button type="submit" block disabled={createAdmin.isPending}>
          {createAdmin.isPending ? t('setup.creating') : t('setup.submit')}
        </Button>
      </form>
    </AuthWindow>
  );
}

function FormError({ error }: { error: Error }) {
  const { t } = useTranslation();
  if (error instanceof ApiError && error.code === 'setup.too-many-attempts') {
    return (
      <Alert tone="danger">
        <p className={styles['alertTitle']}>{t('setup.errors.tooManyTitle')}</p>
        <p className={styles['alertText']}>{t('setup.errors.tooManyText', { count: error.retryAfterSeconds ?? 30 })}</p>
      </Alert>
    );
  }
  const text =
    error instanceof ApiError && error.code === 'setup.already-completed'
      ? t('setup.errors.alreadyCompleted')
      : t('setup.errors.generic');
  return <Alert tone="danger">{text}</Alert>;
}
