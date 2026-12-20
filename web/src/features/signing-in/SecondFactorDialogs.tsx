import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { ApiError, type Schemas } from '@/shared/api';
import { Alert, Button, Dialog, TextField } from '@/shared/ui';
import { useCreateRecoveryCodes, useTurnOffSecondFactor } from './api';
import { WarningIcon } from './icons';
import { useSecondsLeft } from '@/shared/lib';
import styles from './SecuritySettings.module.css';

/** Six digits (spaces allowed) are a code from the app; anything else is taken as a recovery code. */
function turnOffRequest(password: string, typed: string): Schemas['TurnOffSecondFactorRequest'] {
  return /^[\d\s]{6,}$/.test(typed.trim()) ? { password, code: typed } : { password, recoveryCode: typed };
}

/** The wait after too many wrong passwords or codes, from the server's answer. */
function useWait() {
  const [waitUntil, setWaitUntil] = useState<number>();
  const secondsLeft = useSecondsLeft(waitUntil);
  return {
    secondsLeft,
    waiting: secondsLeft > 0,
    onError: (error: Error) => {
      if (error instanceof ApiError && error.code === 'auth.too-many-attempts') {
        setWaitUntil(Date.now() + (error.retryAfterSeconds ?? 30) * 1000);
      }
    },
  };
}

/**
 * "Turn off your second factor?" (CORE-AUTH-4): the password and a current code from the app, or a recovery code in
 * the same field for a lost phone.
 */
export function TurnOffDialog({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation();
  const turnOff = useTurnOffSecondFactor();
  const wait = useWait();
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [missing, setMissing] = useState<'password' | 'code'>();

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const empty = !password ? 'password' : !code.trim() ? 'code' : undefined;
    setMissing(empty);
    if (empty) {
      event.currentTarget.querySelectorAll('input')[empty === 'password' ? 0 : 1]?.focus();
      return;
    }
    turnOff.mutate(turnOffRequest(password, code), { onSuccess: onDone, onError: wait.onError });
  }

  const errorCode = turnOff.error instanceof ApiError ? turnOff.error.code : turnOff.error ? 'generic' : undefined;
  const shown = wait.waiting ? undefined : errorCode;
  return (
    <Dialog title={t('turnOff.title')} icon={<WarningIcon />} onClose={onClose}>
      <p>{t('turnOff.text')}</p>
      <form className={styles['dialogForm']} onSubmit={submit} noValidate>
        <TextField
          label={t('turnOff.password')}
          type="password"
          autoComplete="current-password"
          value={password}
          error={
            missing === 'password'
              ? t('security.errors.currentPasswordRequired')
              : shown === 'auth.wrong-password'
                ? t('security.errors.wrongPassword')
                : undefined
          }
          onChange={(event) => {
            setPassword(event.target.value);
            setMissing(undefined);
          }}
        />
        <TextField
          label={t('turnOff.code')}
          mono
          placeholder="123 456"
          autoComplete="one-time-code"
          autoCapitalize="none"
          spellCheck={false}
          value={code}
          hint={t('turnOff.lostPhone')}
          error={
            missing === 'code'
              ? t('security.errors.codeRequired')
              : shown === 'auth.wrong-code'
                ? t('security.errors.wrongCode')
                : undefined
          }
          onChange={(event) => {
            setCode(event.target.value);
            setMissing(undefined);
          }}
        />
        {wait.waiting && <Alert tone="warning">{t('security.errors.tooMany', { count: wait.secondsLeft })}</Alert>}
        {shown === 'auth.second-factor-unreadable' && (
          <Alert tone="danger">{t('security.errors.appCodeUnreadable')}</Alert>
        )}
        {shown &&
          ![
            'auth.wrong-password',
            'auth.wrong-code',
            'auth.too-many-attempts',
            'auth.second-factor-unreadable',
          ].includes(shown) && <Alert tone="danger">{t('security.errors.generic')}</Alert>}
        <div className={styles['dialogActions']}>
          <Button variant="quiet" onClick={onClose}>
            {t('turnOff.cancel')}
          </Button>
          <Button type="submit" variant="danger" disabled={turnOff.isPending || wait.waiting}>
            {t('turnOff.submit')}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}

/** Asks for the password before a new set of recovery codes replaces the old one (CORE-AUTH-6). */
export function NewCodesDialog({ onClose, onDone }: { onClose: () => void; onDone: (codes: string[]) => void }) {
  const { t } = useTranslation();
  const create = useCreateRecoveryCodes();
  const wait = useWait();
  const [password, setPassword] = useState('');
  const [missing, setMissing] = useState(false);

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!password) {
      setMissing(true);
      event.currentTarget.querySelector('input')?.focus();
      return;
    }
    create.mutate(password, {
      onSuccess: (result) => {
        onDone(result.codes);
      },
      onError: wait.onError,
    });
  }

  const errorCode = create.error instanceof ApiError ? create.error.code : create.error ? 'generic' : undefined;
  const shown = wait.waiting ? undefined : errorCode;
  return (
    <Dialog title={t('newCodes.title')} icon={<WarningIcon />} onClose={onClose}>
      <p>{t('newCodes.text')}</p>
      <form className={styles['dialogForm']} onSubmit={submit} noValidate>
        <TextField
          label={t('newCodes.password')}
          type="password"
          autoComplete="current-password"
          value={password}
          error={
            missing
              ? t('security.errors.currentPasswordRequired')
              : shown === 'auth.wrong-password'
                ? t('security.errors.wrongPassword')
                : undefined
          }
          onChange={(event) => {
            setPassword(event.target.value);
            setMissing(false);
          }}
        />
        {wait.waiting && <Alert tone="warning">{t('security.errors.tooMany', { count: wait.secondsLeft })}</Alert>}
        {shown && !['auth.wrong-password', 'auth.too-many-attempts'].includes(shown) && (
          <Alert tone="danger">{t('security.errors.generic')}</Alert>
        )}
        <div className={styles['dialogActions']}>
          <Button variant="quiet" onClick={onClose}>
            {t('newCodes.cancel')}
          </Button>
          <Button type="submit" disabled={create.isPending || wait.waiting}>
            {t('newCodes.submit')}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
