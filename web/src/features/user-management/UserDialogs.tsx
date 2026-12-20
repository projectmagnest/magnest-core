import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ApiError, type Schemas } from '@/shared/api';
import { useFormatShortDate, useFormatTime } from '@/shared/lib';
import { Alert, Button, Dialog, TextField } from '@/shared/ui';
import { useChangeUser } from './api';
import { KeyIcon, TrashIcon } from './icons';
import { LinkCreatedDialog } from './LinkCreatedDialog';
import styles from './UserManagement.module.css';

const RESTORE_DAYS = 30;

/** "Reset link for …" (CORE-USER-7): the new link to copy once; Magnest does not send it. */
export function ResetLinkCreated({
  name,
  link,
  onClose,
}: {
  name: string;
  link: Schemas['CreatedLink'];
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const date = useFormatShortDate();
  const time = useFormatTime();
  return (
    <LinkCreatedDialog
      title={t('linkCreated.resetTitle', { name })}
      text={t('linkCreated.resetText', { name })}
      path={link.path}
      footer={t('linkCreated.resetFooter', { date: date(link.expiresAt), time: time(link.expiresAt) })}
      onClose={onClose}
      actions={<Button onClick={onClose}>{t('linkCreated.done')}</Button>}
    />
  );
}

/**
 * Confirms turning off a lost second factor (CORE-USER-8). The password stays; the user sees a notice after the next
 * sign-in. Calls [onDone] with the user as they are now; also when it was off already (another admin was quicker).
 */
export function TurnOffSecondFactorDialog({
  user,
  onDone,
  onClose,
}: {
  user: Schemas['AdminUser'];
  onDone: (user: Schemas['AdminUser'] | undefined) => void;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const change = useChangeUser();
  const name = user.displayName;
  return (
    <Dialog title={t('turnOffSecondFactor.title', { name })} icon={<KeyIcon />} onClose={onClose}>
      <p className={styles['dialogText']}>{t('turnOffSecondFactor.text', { name })}</p>
      <p className={styles['dialogText']}>{t('turnOffSecondFactor.notice', { name })}</p>
      {change.isError && <Alert tone="danger">{t('userPanel.failed')}</Alert>}
      <div className={styles['dialogButtons']}>
        <Button variant="quiet" onClick={onClose}>
          {t('turnOffSecondFactor.cancel')}
        </Button>
        <Button
          disabled={change.isPending}
          onClick={() => {
            change.mutate(
              { userId: user.id, action: 'turn-off-second-factor' },
              {
                onSuccess: onDone,
                onError: (error) => {
                  if (error instanceof ApiError && error.code === 'users.second-factor-off') onDone(undefined);
                },
              },
            );
          }}
        >
          {t('turnOffSecondFactor.confirm')}
        </Button>
      </div>
    </Dialog>
  );
}

/**
 * Confirms deleting an account (CORE-USER-10): the admin types the username; the server checks it again. Content and
 * shares disappear at once; the account can be restored for 30 days. Nobody deletes themselves, so an active admin
 * always stays (the server checks).
 */
export function DeleteUserDialog({
  user,
  onDeleted,
  onClose,
}: {
  user: Schemas['AdminUser'];
  onDeleted: () => void;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const date = useFormatShortDate();
  const change = useChangeUser();
  const [typed, setTyped] = useState('');
  const [removedOn] = useState(() => new Date(Date.now() + RESTORE_DAYS * 24 * 3600 * 1000).toISOString());
  const name = user.displayName;
  const matches = typed.trim().toLowerCase() === user.username.toLowerCase();
  const mismatch = change.error instanceof ApiError && change.error.code === 'users.confirmation-mismatch';

  return (
    <Dialog title={t('deleteUser.title', { name })} icon={<TrashIcon />} iconTone="danger" onClose={onClose}>
      <p className={styles['dialogText']}>{t('deleteUser.text', { name })}</p>
      <Alert tone="info" title={t('deleteUser.restoreTitle')}>
        {t('deleteUser.restoreText', { date: date(removedOn) })}
      </Alert>
      <form
        className={styles['dialogForm']}
        onSubmit={(event) => {
          event.preventDefault();
          if (!matches) return;
          change.mutate({ userId: user.id, action: 'delete', confirmUsername: typed }, { onSuccess: onDeleted });
        }}
      >
        <TextField
          label={t('deleteUser.confirmLabel', { username: user.username })}
          placeholder={user.username}
          autoComplete="off"
          spellCheck={false}
          autoCapitalize="none"
          value={typed}
          error={mismatch ? t('deleteUser.mismatch') : undefined}
          onChange={(event) => {
            setTyped(event.target.value);
          }}
        />
        {change.isError && !mismatch && <Alert tone="danger">{t('userPanel.failed')}</Alert>}
        <div className={styles['dialogButtons']}>
          <Button type="button" variant="quiet" onClick={onClose}>
            {t('deleteUser.cancel')}
          </Button>
          <Button type="submit" variant="danger" disabled={!matches || change.isPending}>
            {t('deleteUser.confirm')}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
