import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { ApiError, type Schemas } from '@/shared/api';
import { useFormatBytes, useFormatShortDate } from '@/shared/lib';
import { Alert, Button, SidePanel, SidePanelRow, SidePanelSection, Tag, Toggle } from '@/shared/ui';
import { useChangeUser, useCreateResetLink } from './api';
import { LastAdminDialog } from './LastAdminDialog';
import { DeleteUserDialog, ResetLinkCreated, TurnOffSecondFactorDialog } from './UserDialogs';
import { UserAvatar } from './UserAvatar';
import { useUserLabels } from './userLabels';
import styles from './UserManagement.module.css';

type Confirming = 'turn-off-second-factor' | 'delete';

/**
 * The actions on one user in Admin › Users (CORE-USER-5 to 10): the Admin role; sign-in help with a reset link and
 * turning off a lost second factor; disable, enable and delete. Role and account state act at once; turning off and
 * deleting ask first. The server keeps the last active admin, explained in a dialog. Never anything the user keeps.
 * [onDeleted] is called after the account was deleted; the panel is closed then.
 */
export function UserPanel({
  user: initial,
  onClose,
  onDeleted,
}: {
  user: Schemas['AdminUser'];
  onClose: () => void;
  onDeleted: (user: Schemas['AdminUser']) => void;
}) {
  const { t } = useTranslation();
  const labels = useUserLabels();
  const bytes = useFormatBytes();
  const date = useFormatShortDate();
  const change = useChangeUser();
  const resetLink = useCreateResetLink();
  const [user, setUser] = useState(initial);
  const [lastAdmin, setLastAdmin] = useState(false);
  const [confirming, setConfirming] = useState<Confirming>();
  const [link, setLink] = useState<Schemas['CreatedLink']>();
  const name = user.displayName;
  const isAdmin = user.roles.includes('admin');
  const active = user.status === 'active';

  function run(action: 'grant-admin' | 'revoke-admin' | 'disable' | 'enable') {
    change.mutate(
      { userId: user.id, action },
      {
        onSuccess: setUser,
        onError: (error) => {
          if (error instanceof ApiError && error.code === 'users.last-admin') setLastAdmin(true);
        },
      },
    );
  }

  const failed =
    resetLink.isError ||
    (change.isError && !(change.error instanceof ApiError && change.error.code === 'users.last-admin'));
  return (
    <SidePanel
      title={name}
      closeLabel={t('userPanel.close')}
      onClose={onClose}
      leading={<UserAvatar id={user.id} name={name} size="large" />}
      subtitle={
        <>
          <span className={styles['muted']}>
            {t('userPanel.details', {
              username: user.username,
              date: date(user.joinedAt),
              storage: bytes(user.storageBytes),
            })}
          </span>
          <span className={styles['tags']}>
            {user.roles.map((role) => (
              <Tag key={role} tone={labels.roleTone(role)}>
                {labels.role(role)}
              </Tag>
            ))}
            <Tag tone={labels.statusTone(user.status)}>{labels.status(user.status)}</Tag>
          </span>
        </>
      }
    >
      {failed && (
        <div className={styles['panelAlert']}>
          <Alert tone="danger">{t('userPanel.failed')}</Alert>
        </div>
      )}
      <SidePanelSection title={t('userPanel.role')}>
        <SidePanelRow
          title={t('users.roleAdmin')}
          text={active || isAdmin ? t('userPanel.adminText') : t('userPanel.adminEnableFirst')}
          action={
            <Toggle
              checked={isAdmin}
              label={t('userPanel.adminFor', { name })}
              disabled={change.isPending || (!active && !isAdmin)}
              onChange={(on) => {
                run(on ? 'grant-admin' : 'revoke-admin');
              }}
            />
          }
        />
      </SidePanelSection>
      {active && !user.isYou && (
        <SidePanelSection title={t('userPanel.signInHelp')}>
          <SidePanelRow
            title={t('userPanel.resetLink')}
            text={t('userPanel.resetLinkText')}
            action={
              <Button
                variant="secondary"
                size="small"
                aria-label={t('userPanel.createLinkFor', { name })}
                disabled={resetLink.isPending}
                onClick={() => {
                  resetLink.mutate(user.id, { onSuccess: setLink });
                }}
              >
                {t('userPanel.createLink')}
              </Button>
            }
          />
          <SidePanelRow
            title={t('userPanel.secondFactor')}
            text={
              user.secondFactorSince
                ? t('userPanel.secondFactorOn', { date: date(user.secondFactorSince) })
                : t('userPanel.secondFactorOff')
            }
            action={
              user.secondFactorSince && (
                <Button
                  variant="secondary"
                  size="small"
                  onClick={() => {
                    setConfirming('turn-off-second-factor');
                  }}
                >
                  {t('userPanel.turnOff')}
                </Button>
              )
            }
          />
        </SidePanelSection>
      )}
      <SidePanelSection title={t('userPanel.account')}>
        {active ? (
          <SidePanelRow
            title={t('userPanel.disable')}
            text={user.isYou ? t('userPanel.disableYourself') : t('userPanel.disableText', { name })}
            action={
              <Button
                variant="secondary"
                size="small"
                disabled={change.isPending || user.isYou}
                onClick={() => {
                  run('disable');
                }}
              >
                {t('userPanel.disable')}
              </Button>
            }
          />
        ) : (
          <SidePanelRow
            title={t('userPanel.enable')}
            text={t('userPanel.enableText', { name })}
            action={
              <Button
                size="small"
                disabled={change.isPending}
                onClick={() => {
                  run('enable');
                }}
              >
                {t('userPanel.enable')}
              </Button>
            }
          />
        )}
        <SidePanelRow
          title={t('userPanel.delete')}
          text={user.isYou ? t('userPanel.deleteYourself') : t('userPanel.deleteText')}
          action={
            <Button
              variant="danger-outline"
              size="small"
              disabled={user.isYou}
              onClick={() => {
                setConfirming('delete');
              }}
            >
              {t('userPanel.delete')}
            </Button>
          }
        />
      </SidePanelSection>
      {link && (
        <ResetLinkCreated
          name={name}
          link={link}
          onClose={() => {
            setLink(undefined);
          }}
        />
      )}
      {confirming === 'turn-off-second-factor' && (
        <TurnOffSecondFactorDialog
          user={user}
          onDone={(changed) => {
            setUser(changed ?? { ...user, secondFactorSince: null });
            setConfirming(undefined);
          }}
          onClose={() => {
            setConfirming(undefined);
          }}
        />
      )}
      {confirming === 'delete' && (
        <DeleteUserDialog
          user={user}
          onDeleted={() => {
            onDeleted(user);
          }}
          onClose={() => {
            setConfirming(undefined);
          }}
        />
      )}
      {lastAdmin && (
        <LastAdminDialog
          name={name}
          onClose={() => {
            setLastAdmin(false);
          }}
        />
      )}
    </SidePanel>
  );
}
