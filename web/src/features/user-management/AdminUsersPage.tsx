import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import type { Schemas } from '@/shared/api';
import {
  useDebouncedValue,
  useFormatBytes,
  useFormatLastUse,
  useFormatShortDate,
  useFormatTimeLeft,
} from '@/shared/lib';
import { Alert, AppPage, Button, LoadMore, Tabs, Tag } from '@/shared/ui';
import { InvitationCreated } from './AdminInvitationsPage';
import { useChangeUser, useCreateInvitation, useUserCounts, useUsers, type UserListStatus } from './api';
import { SearchIcon } from './icons';
import { UserAvatar } from './UserAvatar';
import { useUserLabels } from './userLabels';
import { UserPanel } from './UserPanel';
import styles from './UserManagement.module.css';

export const ADMIN_USERS_PATH = '/admin/users';

/**
 * Admin › Users (CORE-USER-4, 10): everyone who can sign in, with roles, status, last use and storage; never anything
 * they keep. Searched on the server, loaded in parts. "Manage" opens the actions on one user; "Invite someone" makes an
 * invitation link (CORE-USER-1). The Deleted tab lists deleted accounts that can still be restored.
 */
export function AdminUsersPage() {
  const { t } = useTranslation();
  const [tab, setTab] = useState<UserListStatus>('current');
  const [search, setSearch] = useState('');
  const query = useDebouncedValue(search);
  const users = useUsers(query, tab);
  const counts = useUserCounts();
  const invite = useCreateInvitation();
  const [invitation, setInvitation] = useState<Schemas['CreatedLink']>();
  const [managed, setManaged] = useState<Schemas['AdminUser']>();
  const [deleted, setDeleted] = useState<Schemas['AdminUser']>();
  const plainHttp = globalThis.location.protocol === 'http:';

  return (
    <AppPage
      wide
      title={t('users.title')}
      description={<p>{t('users.description')}</p>}
      actions={
        <Button
          size="small"
          disabled={invite.isPending}
          onClick={() => {
            invite.mutate(undefined, { onSuccess: setInvitation });
          }}
        >
          {t('users.invite')}
        </Button>
      }
    >
      {plainHttp && (
        <Alert tone="warning" title={t('users.httpTitle')}>
          {t('users.httpText')}
        </Alert>
      )}
      {invite.isError && <Alert tone="danger">{t('invitations.createFailed')}</Alert>}
      <div className={styles['toolbar']}>
        <Tabs
          label={t('users.tabs')}
          selected={tab}
          onSelect={setTab}
          items={[
            { id: 'current', label: t('users.tabUsers'), count: counts.data?.current },
            { id: 'deleted', label: t('users.tabDeleted'), count: counts.data?.deleted },
          ]}
        />
        <div className={styles['search']}>
          <SearchIcon />
          <input
            type="search"
            aria-label={t('users.search')}
            placeholder={t('users.searchPlaceholder')}
            value={search}
            onChange={(event) => {
              setSearch(event.target.value);
            }}
          />
        </div>
      </div>
      {deleted && <Alert tone="success">{t('users.deletedNotice', { name: deleted.displayName })}</Alert>}
      {users.error && <Alert tone="danger">{t('users.loadFailed')}</Alert>}
      {tab === 'deleted' && (
        <Alert tone="info" title={t('users.deletedTitle')}>
          {t('users.deletedText')}
        </Alert>
      )}
      {!users.isPending && !users.error && (
        <div className={styles['table']}>
          {users.items.length === 0 ? (
            <p className={styles['empty']}>
              {tab === 'deleted' && !search.trim() ? t('users.noDeleted') : t('users.noMatch')}
            </p>
          ) : tab === 'deleted' ? (
            <DeletedUsersTable users={users.items} />
          ) : (
            <CurrentUsersTable
              users={users.items}
              onManage={(user) => {
                setDeleted(undefined);
                setManaged(user);
              }}
            />
          )}
        </div>
      )}
      <LoadMore
        hasMore={users.hasMore}
        loading={users.isLoadingMore}
        failed={users.loadMoreFailed}
        onLoadMore={users.loadMore}
        shown={users.items.length}
      />
      <p className={styles['note']}>{t('users.note')}</p>
      {managed && (
        <UserPanel
          user={managed}
          onClose={() => {
            setManaged(undefined);
          }}
          onDeleted={(user) => {
            setManaged(undefined);
            setDeleted(user);
          }}
        />
      )}
      {invitation && (
        <InvitationCreated
          link={invitation}
          onClose={() => {
            setInvitation(undefined);
          }}
        />
      )}
    </AppPage>
  );
}

/** Users that are not deleted (CORE-USER-4). */
function CurrentUsersTable({
  users,
  onManage,
}: {
  users: Schemas['AdminUser'][];
  onManage: (user: Schemas['AdminUser']) => void;
}) {
  const { t } = useTranslation();
  const labels = useUserLabels();
  const bytes = useFormatBytes();
  const lastUse = useFormatLastUse();
  return (
    <table>
      <thead>
        <tr>
          <th scope="col">{t('users.user')}</th>
          <th scope="col">{t('users.roles')}</th>
          <th scope="col">{t('users.statusColumn')}</th>
          <th scope="col">{t('users.lastUse')}</th>
          <th scope="col">{t('users.storage')}</th>
          <th scope="col">
            <span className={styles['visuallyHidden']}>{t('invitations.actions')}</span>
          </th>
        </tr>
      </thead>
      <tbody>
        {users.map((user) => (
          <tr key={user.id}>
            <td>
              <span className={styles['person']}>
                <UserAvatar id={user.id} name={user.displayName} />
                <span className={styles['names']}>
                  <span className={styles['name']}>
                    {user.displayName}
                    {user.isYou && <Tag>{t('users.you')}</Tag>}
                  </span>
                  <span className={styles['small']}>{user.username}</span>
                </span>
              </span>
            </td>
            <td>
              <span className={styles['tags']}>
                {user.roles.map((role) => (
                  <Tag key={role} tone={labels.roleTone(role)}>
                    {labels.role(role)}
                  </Tag>
                ))}
              </span>
            </td>
            <td>
              <Tag tone={labels.statusTone(user.status)}>{labels.status(user.status)}</Tag>
            </td>
            <td className={styles['muted']}>
              {user.lastUsedAt ? (lastUse(user.lastUsedAt) ?? t('users.now')) : t('users.never')}
            </td>
            <td className={[styles['muted'], styles['number']].join(' ')}>{bytes(user.storageBytes)}</td>
            <td className={styles['right']}>
              <Button
                variant="secondary"
                size="small"
                aria-label={t('users.manageUser', { name: user.displayName })}
                onClick={() => {
                  onManage(user);
                }}
              >
                {t('users.manage')}
              </Button>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/** Deleted accounts that can still be restored, newest deletion first (CORE-USER-10). */
function DeletedUsersTable({ users }: { users: Schemas['AdminUser'][] }) {
  const { t } = useTranslation();
  const labels = useUserLabels();
  const bytes = useFormatBytes();
  const date = useFormatShortDate();
  const timeLeft = useFormatTimeLeft();
  const restore = useChangeUser();
  return (
    <>
      {restore.isError && <Alert tone="danger">{t('users.restoreFailed')}</Alert>}
      <table>
        <thead>
          <tr>
            <th scope="col">{t('users.user')}</th>
            <th scope="col">{t('users.statusColumn')}</th>
            <th scope="col">{t('users.deletedColumn')}</th>
            <th scope="col">{t('users.removedColumn')}</th>
            <th scope="col">{t('users.storage')}</th>
            <th scope="col">
              <span className={styles['visuallyHidden']}>{t('invitations.actions')}</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {users.map((user) => (
            <tr key={user.id}>
              <td>
                <span className={styles['person']}>
                  <UserAvatar id={user.id} name={user.displayName} />
                  <span className={styles['names']}>
                    <span className={styles['name']}>{user.displayName}</span>
                    <span className={styles['small']}>{user.username}</span>
                  </span>
                </span>
              </td>
              <td>
                <Tag tone={labels.statusTone(user.status)}>{labels.status(user.status)}</Tag>
              </td>
              <td className={styles['muted']}>
                {user.deletion &&
                  t('users.deletedBy', {
                    date: date(user.deletion.deletedAt),
                    name: user.deletion.deletedBy.displayName,
                  })}
              </td>
              <td>
                {user.deletion && (
                  <span className={styles['names']}>
                    <span>{date(user.deletion.removedAt)}</span>
                    <span className={styles['small']}>{timeLeft(user.deletion.removedAt)}</span>
                  </span>
                )}
              </td>
              <td className={[styles['muted'], styles['number']].join(' ')}>{bytes(user.storageBytes)}</td>
              <td className={styles['right']}>
                <Button
                  variant="secondary"
                  size="small"
                  aria-label={t('users.restoreUser', { name: user.displayName })}
                  disabled={restore.isPending}
                  onClick={() => {
                    restore.mutate({ userId: user.id, action: 'restore' });
                  }}
                >
                  {t('users.restore')}
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  );
}
