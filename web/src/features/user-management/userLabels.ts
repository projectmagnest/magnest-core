import { useTranslation } from 'react-i18next';
import type { Schemas } from '@/shared/api';

type Tone = 'success' | 'warning' | 'danger';

/** Texts and tag tones for roles and statuses, in the order the list shows roles (Admin first). */
export function useUserLabels() {
  const { t } = useTranslation();
  return {
    role: (role: Schemas['Role']) => (role === 'admin' ? t('users.roleAdmin') : t('users.roleMember')),
    roleTone: (role: Schemas['Role']) => (role === 'admin' ? ('secondary' as const) : ('neutral' as const)),
    status: (status: Schemas['UserStatus']) => t(`users.status.${status}`),
    statusTone: (status: Schemas['UserStatus']): Tone =>
      status === 'active' ? 'success' : status === 'disabled' ? 'warning' : 'danger',
  };
}
