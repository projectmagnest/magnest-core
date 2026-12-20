import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { ApiError } from '@/shared/api';
import { Alert, AppPage, Button, Card, Tag, TextField } from '@/shared/ui';
import { useChangePassword, useSecondFactor, useSignedInUser } from './api';
import { useFormatDate } from '@/shared/lib';
import { RecoveryCodesView } from './RecoveryCodesView';
import { NewCodesDialog, TurnOffDialog } from './SecondFactorDialogs';
import { useSecondsLeft } from '@/shared/lib';
import styles from './SecuritySettings.module.css';

export const SECURITY_PATH = '/settings/security';
export const TURN_ON_PATH = '/settings/security/second-factor';

/**
 * Settings › Security: the second factor on or off (CORE-AUTH-4), recovery codes left and a new set (CORE-AUTH-6),
 * and changing the password (CORE-AUTH-9). Admins without a second factor are warned.
 */
export function SecuritySettingsPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const formatDate = useFormatDate();
  const { data: user } = useSignedInUser();
  const status = useSecondFactor();
  const [dialog, setDialog] = useState<'turn-off' | 'new-codes'>();
  const [newCodes, setNewCodes] = useState<string[]>();
  const [turnedOff, setTurnedOff] = useState(false);

  if (!user) return null;
  if (newCodes) {
    return (
      <RecoveryCodesView
        codes={newCodes}
        username={user.username}
        onDone={() => {
          setNewCodes(undefined);
        }}
      />
    );
  }

  const isAdmin = user.roles.includes('admin');
  const secondFactor = status.data;

  return (
    <AppPage title={t('security.title')} description={<p>{t('security.description')}</p>}>
      {status.isError && <Alert tone="danger">{t('security.loadFailed')}</Alert>}
      {isAdmin && secondFactor?.enabled === false && (
        <Alert tone="warning" title={t('security.adminWithoutTitle')}>
          {t('security.adminWithoutText')}
        </Alert>
      )}
      {turnedOff && secondFactor?.enabled === false && <Alert tone="success">{t('security.turnedOff')}</Alert>}
      {secondFactor && !secondFactor.enabled && (
        <Card title={t('security.secondFactor')} aside={<Tag tone="warning">{t('security.off')}</Tag>}>
          <p>{t('security.offText')}</p>
          <Button className={styles['start']} onClick={() => void navigate(TURN_ON_PATH)}>
            {t('security.add')}
          </Button>
        </Card>
      )}
      {secondFactor?.enabled && (
        <Card title={t('security.secondFactor')} aside={<Tag tone="success">{t('security.on')}</Tag>}>
          {secondFactor.enabledAt && <p>{t('security.addedOn', { date: formatDate(secondFactor.enabledAt) })}</p>}
          <div className={styles['subPanel']}>
            <div>
              <p className={styles['subTitle']}>{t('security.recoveryCodes')}</p>
              <p className={styles['muted']}>{t('security.codesLeft', { left: secondFactor.recoveryCodesLeft })}</p>
            </div>
            <Button
              variant="secondary"
              size="small"
              onClick={() => {
                setDialog('new-codes');
              }}
            >
              {t('security.createCodes')}
            </Button>
          </div>
          <Button
            variant="danger-outline"
            size="small"
            className={styles['start']}
            onClick={() => {
              setDialog('turn-off');
            }}
          >
            {t('security.turnOff')}
          </Button>
        </Card>
      )}
      <PasswordCard />
      {dialog === 'turn-off' && (
        <TurnOffDialog
          onClose={() => {
            setDialog(undefined);
          }}
          onDone={() => {
            setDialog(undefined);
            setTurnedOff(true);
          }}
        />
      )}
      {dialog === 'new-codes' && (
        <NewCodesDialog
          onClose={() => {
            setDialog(undefined);
          }}
          onDone={(codes) => {
            setDialog(undefined);
            setNewCodes(codes);
          }}
        />
      )}
    </AppPage>
  );
}

type PasswordField = 'current' | 'new';

/** Change password: the current one is required, the new one only must not be empty (CORE-AUTH-9). */
function PasswordCard() {
  const { t } = useTranslation();
  const change = useChangePassword();
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [missing, setMissing] = useState<PasswordField>();
  const [waitUntil, setWaitUntil] = useState<number>();
  const secondsLeft = useSecondsLeft(waitUntil);

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    const empty: PasswordField | undefined = !current ? 'current' : !next ? 'new' : undefined;
    setMissing(empty);
    if (empty) {
      event.currentTarget.querySelectorAll('input')[empty === 'current' ? 0 : 1]?.focus();
      return;
    }
    change.mutate(
      { currentPassword: current, newPassword: next },
      {
        onSuccess: () => {
          setCurrent('');
          setNext('');
        },
        onError: (error) => {
          if (error instanceof ApiError && error.code === 'auth.too-many-attempts') {
            setWaitUntil(Date.now() + (error.retryAfterSeconds ?? 30) * 1000);
          }
        },
      },
    );
  }

  const waiting = secondsLeft > 0;
  const errorCode = change.error instanceof ApiError ? change.error.code : change.error ? 'generic' : undefined;
  const shown = waiting ? undefined : errorCode;
  return (
    <Card title={t('security.password')}>
      <p className={styles['muted']}>{t('security.passwordText')}</p>
      {change.isSuccess && <Alert tone="success">{t('security.passwordChanged')}</Alert>}
      {waiting && <Alert tone="warning">{t('security.errors.tooMany', { count: secondsLeft })}</Alert>}
      {shown && !['auth.wrong-password', 'auth.too-many-attempts'].includes(shown) && (
        <Alert tone="danger">{t('security.errors.generic')}</Alert>
      )}
      <form className={styles['form']} onSubmit={submit} noValidate>
        <TextField
          label={t('security.currentPassword')}
          type="password"
          autoComplete="current-password"
          value={current}
          error={
            missing === 'current'
              ? t('security.errors.currentPasswordRequired')
              : shown === 'auth.wrong-password'
                ? t('security.errors.wrongPassword')
                : undefined
          }
          onChange={(event) => {
            setCurrent(event.target.value);
            setMissing(undefined);
            change.reset();
          }}
        />
        <TextField
          label={t('security.newPassword')}
          type="password"
          autoComplete="new-password"
          value={next}
          error={missing === 'new' ? t('security.errors.newPasswordRequired') : undefined}
          onChange={(event) => {
            setNext(event.target.value);
            setMissing(undefined);
          }}
        />
        <Button type="submit" variant="secondary" className={styles['start']} disabled={change.isPending || waiting}>
          {change.isPending ? t('security.changingPassword') : t('security.changePassword')}
        </Button>
      </form>
    </Card>
  );
}
