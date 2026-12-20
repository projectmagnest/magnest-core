import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import type { Schemas } from '@/shared/api';
import { useFormatShortDate, useFormatTimeLeft } from '@/shared/lib';
import { Alert, AppPage, Button, LoadMore } from '@/shared/ui';
import { useCancelInvitation, useCreateInvitation, useInvitations } from './api';
import { LinkCreatedDialog } from './LinkCreatedDialog';
import styles from './UserManagement.module.css';

export const ADMIN_INVITATIONS_PATH = '/admin/invitations';

/**
 * Admin › Invitations (CORE-USER-1, 3): every open invitation with its dates and the admin who made it, newest first
 * and loaded in parts; create a new one, cancel one (it stops working at once).
 */
export function AdminInvitationsPage() {
  const { t } = useTranslation();
  const invitations = useInvitations();
  const create = useCreateInvitation();
  const cancel = useCancelInvitation();
  const shortDate = useFormatShortDate();
  const timeLeft = useFormatTimeLeft();
  const [created, setCreated] = useState<Schemas['CreatedLink']>();

  return (
    <AppPage
      wide
      title={t('invitations.title')}
      description={<p>{t('invitations.description')}</p>}
      actions={
        <Button
          size="small"
          disabled={create.isPending}
          onClick={() => {
            create.mutate(undefined, { onSuccess: setCreated });
          }}
        >
          {t('invitations.create')}
        </Button>
      }
    >
      {create.isError && <Alert tone="danger">{t('invitations.createFailed')}</Alert>}
      {cancel.isError && <Alert tone="danger">{t('invitations.cancelFailed')}</Alert>}
      {invitations.error && <Alert tone="danger">{t('invitations.loadFailed')}</Alert>}
      {!invitations.isPending && !invitations.error && (
        <div className={styles['table']}>
          {invitations.items.length === 0 ? (
            <p className={styles['empty']}>{t('invitations.empty')}</p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th scope="col">{t('invitations.link')}</th>
                  <th scope="col">{t('invitations.created')}</th>
                  <th scope="col">{t('invitations.expires')}</th>
                  <th scope="col">{t('invitations.createdBy')}</th>
                  <th scope="col">
                    <span className={styles['visuallyHidden']}>{t('invitations.actions')}</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {invitations.items.map((invitation) => (
                  <tr key={invitation.id}>
                    <td>
                      <code className={styles['code']}>{`join/${invitation.linkStart}…`}</code>
                    </td>
                    <td className={styles['muted']}>{shortDate(invitation.createdAt)}</td>
                    <td>
                      {shortDate(invitation.expiresAt)}
                      <br />
                      <span className={styles['small']}>{timeLeft(invitation.expiresAt)}</span>
                    </td>
                    <td>
                      <span className={styles['person']}>
                        <span className={styles['avatar']} aria-hidden="true">
                          {invitation.createdBy.displayName.trim().charAt(0).toUpperCase()}
                        </span>
                        {invitation.createdBy.displayName}
                      </span>
                    </td>
                    <td className={styles['right']}>
                      <Button
                        variant="quiet"
                        size="small"
                        aria-label={t('invitations.cancelLink', { link: `join/${invitation.linkStart}…` })}
                        disabled={cancel.isPending && cancel.variables === invitation.id}
                        onClick={() => {
                          cancel.mutate(invitation.id);
                        }}
                      >
                        {t('invitations.cancel')}
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}
      <LoadMore
        hasMore={invitations.hasMore}
        loading={invitations.isLoadingMore}
        failed={invitations.loadMoreFailed}
        onLoadMore={invitations.loadMore}
        shown={invitations.items.length}
      />
      <p className={styles['note']}>{t('invitations.note')}</p>
      {created && (
        <InvitationCreated
          link={created}
          onClose={() => {
            setCreated(undefined);
          }}
        />
      )}
    </AppPage>
  );
}

/** The new link, shown once. Also opened from Admin › Users ("Invite someone"). */
export function InvitationCreated({ link, onClose }: { link: Schemas['CreatedLink']; onClose: () => void }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const date = useFormatShortDate();
  return (
    <LinkCreatedDialog
      title={t('linkCreated.invitationTitle')}
      text={t('linkCreated.invitationText')}
      path={link.path}
      footer={t('linkCreated.invitationFooter', { date: date(link.expiresAt) })}
      onClose={onClose}
      actions={
        <>
          <Button
            variant="secondary"
            onClick={() => {
              onClose();
              void navigate(ADMIN_INVITATIONS_PATH);
            }}
          >
            {t('linkCreated.seeInvitations')}
          </Button>
          <Button onClick={onClose}>{t('linkCreated.done')}</Button>
        </>
      }
    />
  );
}
